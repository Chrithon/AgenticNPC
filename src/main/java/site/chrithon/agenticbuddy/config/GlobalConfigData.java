package site.chrithon.agenticbuddy.config;

import java.util.List;
import java.util.Map;

public record GlobalConfigData(
        String defaultProvider,
        Map<String, LlmProviderConfig> providers,
        int maxAgentsPerPlayer
) {
    public static GlobalConfigData empty() {
        return new GlobalConfigData("moonshot", Map.of(), 5);
    }

    public LlmProviderConfig provider(String id) {
        return providers.get(id);
    }

    public List<String> providerIds() {
        return providers.keySet().stream().sorted().toList();
    }

    public String defaultSelector() {
        LlmProviderConfig provider = provider(defaultProvider);
        if (provider == null) {
            return "";
        }
        String model = provider.primaryModel();
        if (model.isBlank()) {
            return "";
        }
        return new LlmSelector(defaultProvider, model).asString();
    }
}
