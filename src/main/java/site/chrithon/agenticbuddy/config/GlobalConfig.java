package site.chrithon.agenticbuddy.config;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class GlobalConfig {
    private static final Path CONFIG_PATH = Paths.get("config", "agenticbuddy", "agenticbuddy.yaml");
    private static final String DEFAULT_CONFIG_TEMPLATE = "/templates/agenticbuddy-default.yaml";
    private static Map<String, Object> configData = new HashMap<>();

    public static void load() {
        if (!Files.exists(CONFIG_PATH)) {
            createDefaultConfig();
        }

        try {
            configData = parseConfig(Files.readAllLines(CONFIG_PATH));
        } catch (Exception e) {
            configData = new HashMap<>();
        }
    }

    private static Map<String, Object> parseConfig(List<String> lines) {
        ParseState state = new ParseState();
        for (String rawLine : lines) {
            parseLine(rawLine, state);
        }
        return buildParsedConfig(state.defaultProvider, state.providers);
    }

    private static void parseLine(String rawLine, ParseState state) {
        String line = stripComment(rawLine);
        if (line.trim().isEmpty()) {
            return;
        }

        String trimmed = line.trim();
        if (trimmed.startsWith("default_provider:")) {
            state.defaultProvider = parseValue(trimmed.substring("default_provider:".length()).trim());
            return;
        }

        if (line.startsWith("    ") && trimmed.endsWith(":") && !trimmed.contains(" ")) {
            String provider = trimmed.substring(0, trimmed.length() - 1);
            Map<String, Object> providerConfig = new HashMap<>();
            state.currentProvider = provider;
            state.currentProviderConfig = providerConfig;
            state.providers.put(provider, providerConfig);
            return;
        }

        if (state.currentProvider != null && line.startsWith("      ") && trimmed.contains(":")) {
            int sep = trimmed.indexOf(':');
            String key = trimmed.substring(0, sep).trim();
            String value = parseValue(trimmed.substring(sep + 1).trim());
            state.currentProviderConfig.put(key, value);
        }
    }

    private static String stripComment(String line) {
        int commentIndex = line.indexOf('#');
        if (commentIndex >= 0) {
            return line.substring(0, commentIndex);
        }
        return line;
    }

    private static Map<String, Object> buildParsedConfig(String defaultProvider, Map<String, Object> providers) {
        Map<String, Object> parsed = new HashMap<>();
        Map<String, Object> llm = new HashMap<>();
        llm.put("default_provider", defaultProvider);
        llm.put("providers", providers);
        parsed.put("llm", llm);
        return parsed;
    }

    private static class ParseState {
        private String defaultProvider = "moonshot";
        private String currentProvider;
        private Map<String, Object> currentProviderConfig;
        private final Map<String, Object> providers = new HashMap<>();
    }

    private static String parseValue(String value) {
        String v = value.trim();
        if ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'"))) {
            return v.substring(1, v.length() - 1);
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

    @SuppressWarnings("unchecked")
    public static Map<String, Object> getLlmConfig(String providerId) {
        Object llmObj = configData.get("llm");
        if (!(llmObj instanceof Map<?, ?> llmSectionRaw)) {
            return null;
        }
        Object providersObj = llmSectionRaw.get("providers");
        if (!(providersObj instanceof Map<?, ?> providersRaw)) {
            return null;
        }
        Object providerObj = providersRaw.get(providerId);
        if (providerObj instanceof Map<?, ?> providerMapRaw) {
            Map<String, Object> providerMap = new HashMap<>();
            providerMapRaw.forEach((k, v) -> providerMap.put(String.valueOf(k), v));
            return providerMap;
        }
        return null;
    }

    public static Map<String, Object> getLlmConfig(String providerId, String modelName) {
        Map<String, Object> providerConfig = getLlmConfig(providerId);
        if (providerConfig == null) {
            return null;
        }
        providerConfig.put("model", modelName);
        return providerConfig;
    }

    public static List<String> getToolUseModels(String providerId) {
        Map<String, Object> providerConfig = getLlmConfig(providerId);
        if (providerConfig == null) {
            return List.of();
        }
        Object configured = providerConfig.get("tool_models");
        List<String> configuredModels = parseModels(configured);
        if (!configuredModels.isEmpty()) {
            return configuredModels;
        }
        Object defaultModel = providerConfig.get("model");
        if (defaultModel instanceof String m && !m.isBlank()) {
            return List.of(m);
        }
        return List.of();
    }

    private static List<String> parseModels(Object configured) {
        if (!(configured instanceof String raw) || raw.isBlank()) {
            return List.of();
        }
        String content = raw.trim();
        if (content.startsWith("[") && content.endsWith("]")) {
            content = content.substring(1, content.length() - 1).trim();
        }
        if (content.isEmpty()) {
            return List.of();
        }
        List<String> models = new ArrayList<>();
        for (String item : content.split(",")) {
            String model = stripQuotes(item.trim());
            if (!model.isEmpty()) {
                models.add(model);
            }
        }
        if (models.isEmpty()) {
            return List.of();
        }
        return Collections.unmodifiableList(models);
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

    @SuppressWarnings("unchecked")
    public static String getDefaultProvider() {
        Object llmObj = configData.get("llm");
        if (llmObj instanceof Map<?, ?> llmSection) {
            Object provider = llmSection.get("default_provider");
            if (provider instanceof String p && !p.isBlank()) {
                return p;
            }
        }
        return "moonshot";
    }
}
