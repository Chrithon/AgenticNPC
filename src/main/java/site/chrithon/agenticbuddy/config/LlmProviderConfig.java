package site.chrithon.agenticbuddy.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record LlmProviderConfig(
        String id,
        String name,
        String baseUrl,
        String apiKey,
        List<String> models,
        List<String> toolModels,
        Double temperature,
        String toolChoice,
        Integer retryAttempts,
        Long retryBackoffMs,
        Integer memoryMessages,
        Integer maxToolRounds,
        Map<String, Object> extras
) {
    public static LlmProviderConfig empty(String id) {
        return new LlmProviderConfig(id, "", "", "", List.of(), List.of(), null, "", null, null, null, null, Map.of());
    }

    public List<String> availableModels() {
        if (!toolModels.isEmpty()) {
            return toolModels;
        }
        return models;
    }

    public String primaryModel() {
        if (!models.isEmpty()) {
            return models.get(0);
        }
        if (!toolModels.isEmpty()) {
            return toolModels.get(0);
        }
        return "";
    }

    public Map<String, Object> toRuntimeConfig(String selectedModel) {
        Map<String, Object> runtime = new LinkedHashMap<>(extras);
        if (!name.isBlank()) {
            runtime.put("name", name);
        }
        if (!baseUrl.isBlank()) {
            runtime.put("base_url", baseUrl);
        }
        if (!apiKey.isBlank()) {
            runtime.put("api_key", apiKey);
        }
        String model = selectedModel == null || selectedModel.isBlank() ? primaryModel() : selectedModel;
        if (!model.isBlank()) {
            runtime.put("model", model);
        }
        if (!toolModels.isEmpty()) {
            runtime.put("tool_models", List.copyOf(toolModels));
        }
        if (temperature != null) {
            runtime.put("temperature", temperature);
        }
        if (!toolChoice.isBlank()) {
            runtime.put("tool_choice", toolChoice);
        }
        if (retryAttempts != null) {
            runtime.put("retry_attempts", retryAttempts);
        }
        if (retryBackoffMs != null) {
            runtime.put("retry_backoff_ms", retryBackoffMs);
        }
        if (memoryMessages != null) {
            runtime.put("memory_messages", memoryMessages);
        }
        if (maxToolRounds != null) {
            runtime.put("max_tool_rounds", maxToolRounds);
        }
        return runtime;
    }

    public static Builder builder(String id) {
        return new Builder(id);
    }

    public static final class Builder {
        private final String id;
        private String name = "";
        private String baseUrl = "";
        private String apiKey = "";
        private final List<String> models = new ArrayList<>();
        private final List<String> toolModels = new ArrayList<>();
        private Double temperature;
        private String toolChoice = "";
        private Integer retryAttempts;
        private Long retryBackoffMs;
        private Integer memoryMessages;
        private Integer maxToolRounds;
        private final Map<String, Object> extras = new LinkedHashMap<>();

        private Builder(String id) {
            this.id = id;
        }

        public void put(String key, Object value) {
            switch (key) {
                case "name" -> this.name = asString(value);
                case "base_url" -> this.baseUrl = asString(value);
                case "api_key" -> this.apiKey = asString(value);
                case "model" -> replaceList(this.models, asStringList(value));
                case "tool_models" -> replaceList(this.toolModels, asStringList(value));
                case "temperature" -> this.temperature = asDouble(value);
                case "tool_choice" -> this.toolChoice = asString(value);
                case "retry_attempts" -> this.retryAttempts = asInt(value);
                case "retry_backoff_ms" -> this.retryBackoffMs = asLong(value);
                case "memory_messages" -> this.memoryMessages = asInt(value);
                case "max_tool_rounds" -> this.maxToolRounds = asInt(value);
                default -> this.extras.put(key, value);
            }
        }

        public LlmProviderConfig build() {
            return new LlmProviderConfig(
                    id,
                    name,
                    baseUrl,
                    apiKey,
                    List.copyOf(models),
                    List.copyOf(toolModels),
                    temperature,
                    toolChoice,
                    retryAttempts,
                    retryBackoffMs,
                    memoryMessages,
                    maxToolRounds,
                    Map.copyOf(extras)
            );
        }

        private static void replaceList(List<String> target, List<String> values) {
            target.clear();
            target.addAll(values);
        }

        private static String asString(Object value) {
            return value == null ? "" : String.valueOf(value).trim();
        }

        private static List<String> asStringList(Object value) {
            if (value instanceof List<?> list) {
                List<String> result = new ArrayList<>();
                for (Object entry : list) {
                    String text = asString(entry);
                    if (!text.isEmpty()) {
                        result.add(text);
                    }
                }
                return result;
            }
            String text = asString(value);
            return text.isEmpty() ? List.of() : List.of(text);
        }

        private static Double asDouble(Object value) {
            if (value instanceof Number number) {
                return number.doubleValue();
            }
            try {
                String text = asString(value);
                return text.isEmpty() ? null : Double.parseDouble(text);
            } catch (Exception ignored) {
                return null;
            }
        }

        private static Integer asInt(Object value) {
            if (value instanceof Number number) {
                return number.intValue();
            }
            try {
                String text = asString(value);
                return text.isEmpty() ? null : Integer.parseInt(text);
            } catch (Exception ignored) {
                return null;
            }
        }

        private static Long asLong(Object value) {
            if (value instanceof Number number) {
                return number.longValue();
            }
            try {
                String text = asString(value);
                return text.isEmpty() ? null : Long.parseLong(text);
            } catch (Exception ignored) {
                return null;
            }
        }
    }
}
