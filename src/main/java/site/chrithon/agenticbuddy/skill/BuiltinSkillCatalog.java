package site.chrithon.agenticbuddy.skill;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class BuiltinSkillCatalog {
    private static final Map<String, SkillModuleDefinition> DEFINITIONS = createDefinitions();

    private BuiltinSkillCatalog() {
    }

    public static Map<String, SkillModuleDefinition> definitions() {
        return DEFINITIONS;
    }

    public static SkillModuleDefinition get(String id) {
        return DEFINITIONS.get(id);
    }

    public static void registerAll() {
        for (SkillModuleDefinition definition : DEFINITIONS.values()) {
            SkillModuleRegistry.register(definition);
        }
    }

    private static Map<String, SkillModuleDefinition> createDefinitions() {
        Map<String, SkillModuleDefinition> definitions = new LinkedHashMap<>();
        definitions.put("core", new SkillModuleDefinition(
                "core",
                "1.0.0",
                "内置核心技能",
                List.of(),
                List.of(
                        "follow_owner",
                        "disable_follow",
                        "enable_sneak",
                        "disable_sneak",
                        "stay_idle",
                        "equip_sword",
                        "equip_axe",
                        "equip_bow",
                        "equip_crossbow",
                        "equip_pickaxe",
                        "equip_hoe",
                        "equip_shovel"
                ),
                Map.of(),
                false,
                "builtin:core"
        ));
        definitions.put("combat", new SkillModuleDefinition(
                "combat",
                "1.0.0",
                "内置战斗技能",
                List.of("core"),
                List.of(
                        "combat_defend_owner",
                        "combat_set_weapon_mode",
                        "combat_set_shield"
                ),
                Map.of(
                        "weapon_mode", "melee",
                        "shield_enabled", true
                ),
                true,
                "builtin:combat"
        ));
        return Map.copyOf(definitions);
    }
}
