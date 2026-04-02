package site.chrithon.agenticbuddy.config;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

public class GlobalConfig {
    private static final Path CONFIG_PATH = Paths.get("config", "agenticbuddy", "agenticbuddy.yaml");
    private static final String DEFAULT_CONFIG_TEMPLATE = "/templates/agenticbuddy-default.yaml";
    private static GlobalConfigData configData = GlobalConfigData.empty();

    public static void load() {
        if (!Files.exists(CONFIG_PATH)) {
            createDefaultConfig();
        }
        try {
            configData = parseConfig(Files.readAllLines(CONFIG_PATH));
        } catch (Exception e) {
            configData = GlobalConfigData.empty();
        }
    }

    public static GlobalConfigData data() {
        return configData;
    }

    public static Path getConfigPath() {
        return CONFIG_PATH;
    }

    public static void save(GlobalConfigData data) {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            Files.writeString(CONFIG_PATH, toYaml(data), StandardCharsets.UTF_8);
            configData = data;
        } catch (Exception e) {
            throw new IllegalStateException("保存全局配置失败: " + e.getMessage(), e);
        }
    }

    public static List<String> validate(GlobalConfigData data) {
        List<String> errors = new ArrayList<>();
        if (data == null) {
            errors.add("配置不能为空");
            return errors;
        }
        if (data.providers().isEmpty()) {
            errors.add("至少需要配置一个服务商");
            return errors;
        }
        if (data.defaultProvider().isBlank()) {
            errors.add("默认服务商不能为空");
        } else if (!data.providers().containsKey(data.defaultProvider())) {
            errors.add("默认服务商未出现在 provider 列表中: " + data.defaultProvider());
        }
        for (Map.Entry<String, LlmProviderConfig> entry : data.providers().entrySet()) {
            String id = entry.getKey();
            LlmProviderConfig provider = entry.getValue();
            if (id == null || id.isBlank()) {
                errors.add("存在空的服务商 ID");
                continue;
            }
            if (provider.baseUrl().isBlank()) {
                errors.add("服务商 " + id + " 缺少 base_url");
            }
            if (provider.primaryModel().isBlank()) {
                errors.add("服务商 " + id + " 至少需要一个模型");
            }
        }
        return List.copyOf(errors);
    }

    private static GlobalConfigData parseConfig(List<String> lines) {
        ParseState state = new ParseState();
        for (String rawLine : lines) {
            parseLine(rawLine, state);
        }
        return state.build();
    }

    private static void parseLine(String rawLine, ParseState state) {
        String line = stripComment(rawLine);
        if (line.trim().isEmpty()) {
            return;
        }

        String trimmed = line.trim();
        if (trimmed.startsWith("default_provider:")) {
            state.defaultProvider = String.valueOf(parseValue(trimmed.substring("default_provider:".length()).trim())).trim();
            return;
        }

        if ("system:".equals(trimmed)) {
            state.currentProvider = null;
            state.currentProviderConfig = null;
            state.inSystemSection = true;
            return;
        }

        if ("providers:".equals(trimmed)) {
            state.inSystemSection = false;
            state.currentProvider = null;
            state.currentProviderConfig = null;
            return;
        }

        if (line.startsWith("    ") && trimmed.endsWith(":") && !trimmed.contains(" ")) {
            String provider = trimmed.substring(0, trimmed.length() - 1).trim();
            LlmProviderConfig.Builder providerConfig = LlmProviderConfig.builder(provider);
            state.currentProvider = provider;
            state.currentProviderConfig = providerConfig;
            state.providers.put(provider, providerConfig);
            state.inSystemSection = false;
            return;
        }

        if (state.currentProvider != null && line.startsWith("      ") && trimmed.contains(":")) {
            int sep = trimmed.indexOf(':');
            String key = trimmed.substring(0, sep).trim();
            Object value = parseValue(trimmed.substring(sep + 1).trim());
            state.currentProviderConfig.put(key, value);
            return;
        }

        if (state.inSystemSection && line.startsWith("  ") && trimmed.contains(":")) {
            int sep = trimmed.indexOf(':');
            String key = trimmed.substring(0, sep).trim();
            Object value = parseValue(trimmed.substring(sep + 1).trim());
            if ("max_agents_per_player".equals(key) && value instanceof Number number) {
                state.maxAgentsPerPlayer = number.intValue();
            }
        }
    }

    private static String stripComment(String line) {
        int commentIndex = line.indexOf('#');
        if (commentIndex >= 0) {
            return line.substring(0, commentIndex);
        }
        return line;
    }

    private static class ParseState {
        private String defaultProvider = "moonshot";
        private String currentProvider;
        private LlmProviderConfig.Builder currentProviderConfig;
        private boolean inSystemSection = false;
        private int maxAgentsPerPlayer = 5;
        private final Map<String, LlmProviderConfig.Builder> providers = new LinkedHashMap<>();

        private GlobalConfigData build() {
            Map<String, LlmProviderConfig> builtProviders = new LinkedHashMap<>();
            for (Map.Entry<String, LlmProviderConfig.Builder> entry : providers.entrySet()) {
                builtProviders.put(entry.getKey(), entry.getValue().build());
            }
            return new GlobalConfigData(defaultProvider, Map.copyOf(builtProviders), maxAgentsPerPlayer);
        }
    }

    private static Object parseValue(String value) {
        String v = value.trim();
        if (v.startsWith("[") && v.endsWith("]")) {
            String content = v.substring(1, v.length() - 1).trim();
            if (content.isEmpty()) {
                return List.of();
            }
            return List.of(content.split(",")).stream()
                    .map(String::trim)
                    .map(GlobalConfig::stripQuotes)
                    .filter(item -> !item.isEmpty())
                    .toList();
        }
        if ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'"))) {
            return v.substring(1, v.length() - 1);
        }
        if ("true".equalsIgnoreCase(v)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(v)) {
            return Boolean.FALSE;
        }
        try {
            if (v.contains(".")) {
                return Double.parseDouble(v);
            }
            return Integer.parseInt(v);
        } catch (Exception ignored) {
        }
        return v;
    }

    private static void createDefaultConfig() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            String defaultConfig = readTemplate(DEFAULT_CONFIG_TEMPLATE);
            if (defaultConfig == null) {
                defaultConfig = """
                    llm:
                      default_provider: moonshot
                      providers:
                        moonshot:
                          name: "Moonshot AI"
                          base_url: "https://api.moonshot.cn/v1"
                          api_key: "sk-your-key-here"
                          model: "kimi-k2.5"
                          tool_models: ["kimi-k2.5", "kimi-k2-thinking"]
                          temperature: 1
                          tool_choice: "auto"
                    system:
                      max_agents_per_player: 5
                    """;
            }
            Files.writeString(CONFIG_PATH, defaultConfig);
        } catch (Exception ignored) {
        }
    }

    private static String readTemplate(String resourcePath) {
        try (InputStream stream = GlobalConfig.class.getResourceAsStream(resourcePath)) {
            if (stream == null) {
                return null;
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    public static Map<String, Object> getLlmConfig(String providerId) {
        LlmProviderConfig provider = configData.provider(providerId);
        return provider == null ? null : provider.toRuntimeConfig(provider.primaryModel());
    }

    public static Map<String, Object> getLlmConfig(String providerId, String modelName) {
        LlmProviderConfig provider = configData.provider(providerId);
        return provider == null ? null : provider.toRuntimeConfig(modelName);
    }

    public static Map<String, Object> getLlmConfigBySelector(String selector) {
        LlmSelector parsed = LlmSelector.parse(selector);
        if (parsed == null) {
            return null;
        }
        return getLlmConfig(parsed.provider(), parsed.model());
    }

    public static List<String> getToolUseModels(String providerId) {
        LlmProviderConfig provider = configData.provider(providerId);
        return provider == null ? List.of() : provider.availableModels();
    }

    private static String stripQuotes(String value) {
        String v = value;
        if (v.startsWith("\"") && v.endsWith("\"") && v.length() >= 2) {
            return v.substring(1, v.length() - 1).trim();
        }
        if (v.startsWith("'") && v.endsWith("'") && v.length() >= 2) {
            return v.substring(1, v.length() - 1).trim();
        }
        return v;
    }

    public static String getDefaultProvider() {
        return configData.defaultProvider();
    }

    public static String getDefaultSelector() {
        return configData.defaultSelector();
    }

    public static List<String> getProviderIds() {
        return configData.providerIds();
    }

    public static int getMaxAgentsPerPlayer() {
        return configData.maxAgentsPerPlayer();
    }

    private static String toYaml(GlobalConfigData data) {
        StringBuilder builder = new StringBuilder();
        builder.append("llm:\n");
        builder.append("  default_provider: ").append(data.defaultProvider()).append('\n');
        builder.append("  providers:\n");
        for (String providerId : data.providerIds()) {
            LlmProviderConfig provider = data.provider(providerId);
            if (provider == null) {
                continue;
            }
            builder.append("    ").append(providerId).append(":\n");
            appendYamlLine(builder, 6, "name", provider.name());
            appendYamlLine(builder, 6, "base_url", provider.baseUrl());
            appendYamlLine(builder, 6, "api_key", provider.apiKey());
            appendYamlList(builder, 6, "model", provider.models());
            appendYamlList(builder, 6, "tool_models", provider.toolModels());
            appendYamlNumber(builder, 6, "temperature", provider.temperature());
            appendYamlLine(builder, 6, "tool_choice", provider.toolChoice());
            appendYamlNumber(builder, 6, "retry_attempts", provider.retryAttempts());
            appendYamlNumber(builder, 6, "retry_backoff_ms", provider.retryBackoffMs());
            appendYamlNumber(builder, 6, "memory_messages", provider.memoryMessages());
            appendYamlNumber(builder, 6, "max_tool_rounds", provider.maxToolRounds());
            for (Map.Entry<String, Object> extra : provider.extras().entrySet()) {
                appendYamlUnknown(builder, 6, extra.getKey(), extra.getValue());
            }
        }
        builder.append("system:\n");
        builder.append("  max_agents_per_player: ").append(data.maxAgentsPerPlayer()).append('\n');
        return builder.toString();
    }

    private static void appendYamlLine(StringBuilder builder, int indent, String key, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        builder.append(" ".repeat(indent)).append(key).append(": ").append(quote(value)).append('\n');
    }

    private static void appendYamlList(StringBuilder builder, int indent, String key, List<String> values) {
        if (values == null || values.isEmpty()) {
            return;
        }
        builder.append(" ".repeat(indent)).append(key).append(": [");
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                builder.append(", ");
            }
            builder.append(quote(values.get(i)));
        }
        builder.append("]\n");
    }

    private static void appendYamlNumber(StringBuilder builder, int indent, String key, Number value) {
        if (value == null) {
            return;
        }
        builder.append(" ".repeat(indent)).append(key).append(": ").append(value).append('\n');
    }

    private static void appendYamlUnknown(StringBuilder builder, int indent, String key, Object value) {
        if (value == null) {
            return;
        }
        if (value instanceof Number number) {
            appendYamlNumber(builder, indent, key, number);
            return;
        }
        if (value instanceof List<?> list) {
            List<String> text = list.stream().map(String::valueOf).toList();
            appendYamlList(builder, indent, key, text);
            return;
        }
        appendYamlLine(builder, indent, key, String.valueOf(value));
    }

    private static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
