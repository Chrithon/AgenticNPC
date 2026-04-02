package site.chrithon.agenticbuddy.config;

public record LlmSelector(String provider, String model) {
    public static LlmSelector parse(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        int separator = value.indexOf('/');
        if (separator <= 0 || separator == value.length() - 1) {
            return null;
        }
        String provider = value.substring(0, separator).trim();
        String model = value.substring(separator + 1).trim();
        if (provider.isEmpty() || model.isEmpty()) {
            return null;
        }
        return new LlmSelector(provider, model);
    }

    public String asString() {
        return provider + "/" + model;
    }
}
