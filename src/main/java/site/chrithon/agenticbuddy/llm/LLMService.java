package site.chrithon.agenticbuddy.llm;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import site.chrithon.agenticbuddy.skill.BasicSkills;

public class LLMService {
    private static final Logger LOGGER = LoggerFactory.getLogger(LLMService.class);
    private static final String FALLBACK_REPLY = "抱歉，我暂时无法思考（网络异常或模型错误）。";
    private static final String SYSTEM_PROMPT = "你是一个Minecraft里的AI同伴。如果工具可用，你会根据主人的意图调用工具执行动作（如砍树、跟随等）。如果主人一句话包含多个目标，你需要连续调用多个工具直到目标都完成，再回复结果。如果主人只是和你聊天，请用简短的中文回复，表现得像一个真实的助手。在回答时，不要暴露内部推理。";
    private static final int MAX_TOOL_ARGUMENT_CHARS = 16_384;
    private static final int MAX_TOOL_ARGUMENT_DEPTH = 16;

    private final Gson gson = new Gson();
    private final HttpClient httpClient;
    private final String baseUrl;
    private final String apiKey;
    private final String modelName;
    private final double temperature;
    private final String toolChoice;
    private final BasicSkills skills;
    private final List<JsonObject> chatMemory;
    private final int maxAttempts;
    private final long retryBackoffMs;
    private final int maxMemoryMessages;
    private final int maxToolRounds;

    public LLMService(
            String baseUrl,
            String apiKey,
            String modelName,
            double temperature,
            String toolChoice,
            BasicSkills skills,
            int maxAttempts,
            long retryBackoffMs,
            int maxMemoryMessages,
            int maxToolRounds) {
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        this.baseUrl = trimSlash(baseUrl == null ? "https://api.moonshot.cn/v1" : baseUrl);
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.modelName = modelName == null || modelName.isBlank() ? "kimi-k2.5" : modelName;
        this.temperature = temperature;
        this.toolChoice = toolChoice == null || toolChoice.isBlank() ? "auto" : toolChoice;
        this.skills = skills;
        this.maxAttempts = Math.max(1, maxAttempts);
        this.retryBackoffMs = Math.max(0L, retryBackoffMs);
        this.maxMemoryMessages = Math.max(4, maxMemoryMessages);
        this.maxToolRounds = Math.max(1, maxToolRounds);
        this.chatMemory = new ArrayList<>();
    }

    public static LLMService createFromConfig(java.util.Map<String, Object> config, BasicSkills skills) {
        if (config == null) return null;
        String baseUrl = (String) config.getOrDefault("base_url", "https://api.moonshot.cn/v1");
        String apiKey = (String) config.getOrDefault("api_key", "");
        String modelName = (String) config.getOrDefault("model", "kimi-k2.5");
        double temperature = resolveTemperature(config, modelName);
        String toolChoice = resolveString(config.get("tool_choice"), "auto");
        int maxAttempts = resolveInt(config.get("retry_attempts"), 2);
        long retryBackoffMs = resolveLong(config.get("retry_backoff_ms"), 300L);
        int maxMemoryMessages = resolveInt(config.get("memory_messages"), 10);
        int maxToolRounds = resolveInt(config.get("max_tool_rounds"), 4);
        return new LLMService(baseUrl, apiKey, modelName, temperature, toolChoice, skills, maxAttempts, retryBackoffMs, maxMemoryMessages, maxToolRounds);
    }

    private static double resolveTemperature(java.util.Map<String, Object> config, String modelName) {
        Object configured = config.get("temperature");
        if (configured instanceof Number n) {
            return n.doubleValue();
        }
        if (configured instanceof String s) {
            try {
                return Double.parseDouble(s.trim());
            } catch (Exception ignored) {
            }
        }
        String m = modelName == null ? "" : modelName.toLowerCase();
        if (m.contains("kimi-k2.5")) {
            return 1.0;
        }
        return 0.7;
    }

    public CompletableFuture<String> chatAsync(String userMessage) {
        return CompletableFuture.supplyAsync(() -> {
            String prompt = userMessage == null ? "" : userMessage.trim();
            if (prompt.isEmpty()) {
                return FALLBACK_REPLY;
            }
            for (int attempt = 1; attempt <= maxAttempts; attempt++) {
                try {
                    return chatWithToolLoop(prompt);
                } catch (Exception e) {
                    if (isReasoningHistoryError(e)) {
                        if (tryResetMemoryAndRetry(attempt)) {
                            try {
                                return chatWithToolLoop(prompt);
                            } catch (Exception retryError) {
                                LOGGER.error("Failed to call LLM API after memory reset", retryError);
                                return FALLBACK_REPLY;
                            }
                        }
                        LOGGER.error("Failed to reset memory before retry", e);
                        return FALLBACK_REPLY;
                    }
                    if (!shouldRetry(e) || attempt >= maxAttempts) {
                        LOGGER.error("Failed to call LLM API", e);
                        return FALLBACK_REPLY;
                    }
                    sleepBeforeRetry(attempt);
                }
            }
            return FALLBACK_REPLY;
        });
    }

    private boolean tryResetMemoryAndRetry(int attempt) {
        try {
            synchronized (chatMemory) {
                chatMemory.clear();
            }
            if (attempt >= maxAttempts) {
                return false;
            }
            sleepBeforeRetry(attempt);
            return true;
        } catch (Exception e) {
            LOGGER.error("Failed to reset memory before retry", e);
            return false;
        }
    }

    private void sleepBeforeRetry(int attempt) {
        if (retryBackoffMs <= 0L) {
            return;
        }
        int normalizedAttempt = Math.max(1, attempt);
        long exponent = 1L << Math.min(6, normalizedAttempt - 1);
        long baseDelay = retryBackoffMs * exponent;
        long jitter = ThreadLocalRandom.current().nextLong(Math.max(1L, baseDelay / 3L));
        long delay = baseDelay + jitter;
        try {
            Thread.sleep(delay);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean isReasoningHistoryError(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            String message = current.getMessage();
            if (message != null && message.contains("reasoning_content is missing")) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private boolean shouldRetry(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            String message = current.getMessage();
            if (message != null) {
                String lower = message.toLowerCase();
                if (lower.contains("429")
                        || lower.contains("timeout")
                        || lower.contains("timed out")
                        || lower.contains("connection reset")
                        || lower.contains("temporarily unavailable")
                        || lower.contains("overloaded")
                        || lower.contains("engine_overloaded")
                        || lower.contains("http 5")
                        || lower.contains("service unavailable")) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    private String chatWithToolLoop(String prompt) throws Exception {
        appendMemory(userMessage(prompt));
        List<String> usedTools = new ArrayList<>();
        for (int round = 0; round < maxToolRounds; round++) {
            JsonObject response = invokeModel();
            JsonObject message = firstChoiceMessage(response);
            JsonArray toolCalls = message.has("tool_calls") ? message.getAsJsonArray("tool_calls") : null;
            if (toolCalls == null || toolCalls.isEmpty()) {
                String content = message.has("content") && !message.get("content").isJsonNull()
                        ? message.get("content").getAsString()
                        : FALLBACK_REPLY;
                if (!usedTools.isEmpty()) {
                    content = content + "\n已执行: " + String.join(" -> ", usedTools);
                }
                appendMemory(assistantMessage(content));
                return content;
            }
            appendMemory(assistantToolCallMessage(message));
            executeTools(toolCalls, usedTools);
        }
        return FALLBACK_REPLY;
    }

    private JsonObject invokeModel() throws Exception {
        JsonObject payload = new JsonObject();
        payload.addProperty("model", modelName);
        payload.addProperty("temperature", temperature);
        payload.addProperty("tool_choice", toolChoice);
        payload.add("tools", skills.toolDefinitions());
        payload.add("messages", buildRequestMessages());

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/chat/completions"))
                .timeout(Duration.ofSeconds(35))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(payload)))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 400) {
            throw new RuntimeException(response.body());
        }
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    private JsonObject firstChoiceMessage(JsonObject response) {
        JsonArray choices = response.has("choices") ? response.getAsJsonArray("choices") : null;
        if (choices == null || choices.isEmpty()) {
            throw new RuntimeException("empty choices");
        }
        JsonObject first = choices.get(0).getAsJsonObject();
        if (!first.has("message") || first.get("message").isJsonNull()) {
            throw new RuntimeException("missing message");
        }
        return first.getAsJsonObject("message");
    }

    private void executeTools(JsonArray toolCalls, List<String> usedTools) {
        for (JsonElement element : toolCalls) {
            JsonObject call = element.getAsJsonObject();
            String callId = call.has("id") ? call.get("id").getAsString() : "";
            JsonObject function = call.getAsJsonObject("function");
            String name = function.has("name") ? function.get("name").getAsString() : "";
            JsonObject arguments = parseToolArguments(function);
            String toolResult = skills.invoke(name, arguments);
            if (usedTools != null && !name.isBlank()) {
                usedTools.add(name);
            }
            appendMemory(toolMessage(callId, toolResult));
        }
    }

    private JsonObject parseToolArguments(JsonObject function) {
        if (!function.has("arguments") || function.get("arguments").isJsonNull()) {
            return new JsonObject();
        }
        try {
            String argumentsText = function.get("arguments").getAsString();
            if (argumentsText == null || argumentsText.length() > MAX_TOOL_ARGUMENT_CHARS) {
                return new JsonObject();
            }
            JsonElement parsed = JsonParser.parseString(argumentsText);
            if (parsed != null && parsed.isJsonObject() && isWithinDepth(parsed, 0)) {
                return parsed.getAsJsonObject();
            }
        } catch (Exception ignored) {
        }
        return new JsonObject();
    }

    private boolean isWithinDepth(JsonElement element, int depth) {
        if (element == null || element.isJsonNull()) {
            return true;
        }
        if (depth > MAX_TOOL_ARGUMENT_DEPTH) {
            return false;
        }
        if (element.isJsonObject()) {
            for (var entry : element.getAsJsonObject().entrySet()) {
                if (!isWithinDepth(entry.getValue(), depth + 1)) {
                    return false;
                }
            }
            return true;
        }
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                if (!isWithinDepth(child, depth + 1)) {
                    return false;
                }
            }
            return true;
        }
        return true;
    }

    private JsonArray buildRequestMessages() {
        JsonArray messages = new JsonArray();
        messages.add(systemMessage());
        synchronized (chatMemory) {
            for (JsonObject msg : chatMemory) {
                messages.add(msg.deepCopy());
            }
        }
        return messages;
    }

    private void appendMemory(JsonObject message) {
        synchronized (chatMemory) {
            chatMemory.add(message);
            int overflow = chatMemory.size() - maxMemoryMessages;
            if (overflow > 0) {
                chatMemory.subList(0, overflow).clear();
            }
        }
    }

    private JsonObject systemMessage() {
        JsonObject message = new JsonObject();
        message.addProperty("role", "system");
        message.addProperty("content", SYSTEM_PROMPT);
        return message;
    }

    private JsonObject userMessage(String prompt) {
        JsonObject message = new JsonObject();
        message.addProperty("role", "user");
        message.addProperty("content", prompt);
        return message;
    }

    private JsonObject assistantMessage(String content) {
        JsonObject message = new JsonObject();
        message.addProperty("role", "assistant");
        message.addProperty("content", content);
        return message;
    }

    private JsonObject assistantToolCallMessage(JsonObject sourceMessage) {
        JsonObject message = new JsonObject();
        message.addProperty("role", "assistant");
        if (sourceMessage.has("content") && !sourceMessage.get("content").isJsonNull()) {
            message.add("content", sourceMessage.get("content"));
        } else {
            message.addProperty("content", "");
        }
        if (sourceMessage.has("tool_calls")) {
            message.add("tool_calls", sourceMessage.getAsJsonArray("tool_calls").deepCopy());
        }
        if (sourceMessage.has("reasoning_content")) {
            message.add("reasoning_content", sourceMessage.get("reasoning_content"));
        } else {
            message.addProperty("reasoning_content", "");
        }
        return message;
    }

    private JsonObject toolMessage(String toolCallId, String content) {
        JsonObject message = new JsonObject();
        message.addProperty("role", "tool");
        message.addProperty("tool_call_id", toolCallId);
        message.addProperty("content", content == null ? "" : content);
        return message;
    }

    private static int resolveInt(Object value, int fallback) {
        if (value instanceof Number n) {
            return n.intValue();
        }
        if (value instanceof String s) {
            try {
                return Integer.parseInt(s.trim());
            } catch (Exception ignored) {
            }
        }
        return fallback;
    }

    private static long resolveLong(Object value, long fallback) {
        if (value instanceof Number n) {
            return n.longValue();
        }
        if (value instanceof String s) {
            try {
                return Long.parseLong(s.trim());
            } catch (Exception ignored) {
            }
        }
        return fallback;
    }

    private static String resolveString(Object value, String fallback) {
        if (value instanceof String s && !s.isBlank()) {
            return s.trim();
        }
        return fallback;
    }

    private static String trimSlash(String url) {
        String result = url == null ? "" : url.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
