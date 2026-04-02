package site.chrithon.agenticbuddy.kubejs;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import site.chrithon.agenticbuddy.skill.BuiltinSkillCatalog;
import site.chrithon.agenticbuddy.skill.SkillModuleDefinition;
import site.chrithon.agenticbuddy.skill.SkillModuleRegistry;

public class AgenticBuddyKubeJsBridge {
    private static final ThreadLocal<Path> CURRENT_SOURCE_PATH = new ThreadLocal<>();

    static void pushSourcePath(Path path) {
        CURRENT_SOURCE_PATH.set(path);
    }

    static void clearSourcePath() {
        CURRENT_SOURCE_PATH.remove();
    }

    public void registerSkill(Object definition) {
        Map<?, ?> map = asMap(definition);
        String id = stringValue(map.get("id"), "skill");
        String version = stringValue(map.get("version"), "1.0.0");
        String title = stringValue(map.get("title"), id);
        List<String> prerequisites = toStringList(map.get("prerequisites"));
        List<String> tools = toStringList(map.get("tools"));
        Map<String, Object> defaultConfig = toObjectMap(map.get("defaultConfig"));
        boolean hasBuildPlan = map.containsKey("buildPlan");
        Path sourcePath = CURRENT_SOURCE_PATH.get();
        SkillModuleRegistry.register(new SkillModuleDefinition(
                id,
                version,
                title,
                prerequisites,
                tools,
                defaultConfig,
                hasBuildPlan,
                sourcePath == null ? "<unknown>" : sourcePath.toString()
        ));
    }

    public Map<String, Object> extendBuiltinSkill(String id, Object overrides) {
        SkillModuleDefinition definition = BuiltinSkillCatalog.get(id);
        if (definition == null) {
            throw new IllegalArgumentException("未知内置技能: " + id);
        }
        Map<String, Object> merged = new LinkedHashMap<>(exportDefinition(definition));
        Map<?, ?> overrideMap = overrides == null ? Map.of() : asMap(overrides);
        for (Map.Entry<?, ?> entry : overrideMap.entrySet()) {
            String key = stringValue(entry.getKey(), "");
            if (key.isEmpty()) {
                continue;
            }
            Object value = entry.getValue();
            if ("defaultConfig".equals(key) && value instanceof Map<?, ?> configMap) {
                Map<String, Object> config = new LinkedHashMap<>(toObjectMap(merged.get("defaultConfig")));
                config.putAll(toObjectMap(configMap));
                merged.put("defaultConfig", Map.copyOf(config));
                continue;
            }
            merged.put(key, value);
        }
        return merged;
    }

    public void registerBuiltinSkill(String id, Object overrides) {
        registerSkill(extendBuiltinSkill(id, overrides));
    }

    public List<String> registeredSkills() {
        return SkillModuleRegistry.all().stream().map(SkillModuleDefinition::id).sorted().toList();
    }

    public List<String> builtinSkillIds() {
        return BuiltinSkillCatalog.definitions().keySet().stream().sorted().toList();
    }

    public Map<String, Object> builtinSkill(String id) {
        SkillModuleDefinition definition = BuiltinSkillCatalog.get(id);
        return definition == null ? Map.of() : exportDefinition(definition);
    }

    public List<Map<String, Object>> builtinSkills() {
        return exportDefinitions(BuiltinSkillCatalog.definitions().values());
    }

    public List<Map<String, Object>> skillModules() {
        return exportDefinitions(SkillModuleRegistry.all());
    }

    private static Map<?, ?> asMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            return map;
        }
        throw new IllegalArgumentException("registerSkill 需要传入对象字面量");
    }

    private static String stringValue(Object value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? fallback : text;
    }

    private static List<Map<String, Object>> exportDefinitions(Collection<SkillModuleDefinition> definitions) {
        List<Map<String, Object>> exported = new ArrayList<>(definitions.size());
        for (SkillModuleDefinition definition : definitions) {
            exported.add(exportDefinition(definition));
        }
        return List.copyOf(exported);
    }

    private static Map<String, Object> exportDefinition(SkillModuleDefinition definition) {
        Map<String, Object> exported = new LinkedHashMap<>();
        exported.put("id", definition.id());
        exported.put("version", definition.version());
        exported.put("title", definition.title());
        exported.put("prerequisites", definition.prerequisites());
        exported.put("tools", definition.tools());
        exported.put("defaultConfig", definition.defaultConfig());
        exported.put("hasBuildPlan", definition.hasBuildPlan());
        exported.put("sourcePath", definition.sourcePath());
        return Map.copyOf(exported);
    }

    private static List<String> toStringList(Object value) {
        if (value instanceof List<?> list) {
            List<String> result = new ArrayList<>(list.size());
            for (Object entry : list) {
                String text = stringValue(entry, "");
                if (!text.isEmpty()) {
                    result.add(text);
                }
            }
            return List.copyOf(result);
        }
        return List.of();
    }

    private static Map<String, Object> toObjectMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = stringValue(entry.getKey(), "");
                if (!key.isEmpty()) {
                    result.put(key, entry.getValue());
                }
            }
            return Map.copyOf(result);
        }
        return Map.of();
    }
}
