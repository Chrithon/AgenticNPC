package site.chrithon.agenticbuddy.skill;

import java.util.LinkedHashSet;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import site.chrithon.agenticbuddy.entity.BuddyEntity;
import site.chrithon.agenticbuddy.storage.NpcProfileStore;

public class BasicSkills {
    private final BuddyEntity buddy;

    public BasicSkills(BuddyEntity buddy) {
        this.buddy = buddy;
    }

    public void followOwner() {
        buddy.setFollowEnabled(true);
    }

    public void stayIdle() {
        buddy.setActivity("IDLE");
    }

    public void defendOwner() {
        buddy.setActivity("FIGHT");
    }

    public void disableFollow() {
        buddy.setFollowEnabled(false);
    }

    public void preferMelee() {
        buddy.setFightPrefer("melee");
    }

    public void preferRanged() {
        buddy.setFightPrefer("ranged");
    }

    public void enableShield() {
        buddy.setDefendUseShield(true);
    }

    public void disableShield() {
        buddy.setDefendUseShield(false);
    }

    public void enableSneak() {
        buddy.setSneakEnabled(true);
    }

    public void disableSneak() {
        buddy.setSneakEnabled(false);
    }

    public boolean equipSword() {
        return buddy.switchMainHandToSword();
    }

    public boolean equipAxe() {
        return buddy.switchMainHandToAxe();
    }

    public boolean equipBow() {
        return buddy.switchMainHandToBow();
    }

    public boolean equipCrossbow() {
        return buddy.switchMainHandToCrossbow();
    }

    public boolean equipPickaxe() {
        return buddy.switchMainHandToPickaxe();
    }

    public boolean equipHoe() {
        return buddy.switchMainHandToHoe();
    }

    public boolean equipShovel() {
        return buddy.switchMainHandToShovel();
    }

    public JsonArray toolDefinitions() {
        JsonArray tools = new JsonArray();
        tools.add(buildTool("follow_owner", "让智能体跟随主人"));
        tools.add(buildTool("disable_follow", "关闭跟随主人"));
        tools.add(buildTool("enable_sneak", "让智能体进入潜行状态"));
        tools.add(buildTool("disable_sneak", "让智能体退出潜行状态"));
        tools.add(buildTool("stay_idle", "让智能体原地待命"));
        tools.add(buildTool("equip_sword", "立刻把主手切换为剑（如果背包里有）"));
        tools.add(buildTool("equip_axe", "立刻把主手切换为斧（如果背包里有）"));
        tools.add(buildTool("equip_bow", "立刻把主手切换为弓（如果背包里有）"));
        tools.add(buildTool("equip_crossbow", "立刻把主手切换为弩（如果背包里有）"));
        tools.add(buildTool("equip_pickaxe", "立刻把主手切换为镐（如果背包里有）"));
        tools.add(buildTool("equip_hoe", "立刻把主手切换为锄头（如果背包里有）"));
        tools.add(buildTool("equip_shovel", "立刻把主手切换为铲子（如果背包里有）"));
        appendRegisteredSkillTools(tools);
        return tools;
    }

    public String invoke(String toolName) {
        return invoke(toolName, new JsonObject());
    }

    public String invoke(String toolName, JsonObject arguments) {
        return switch (toolName) {
            case "follow_owner" -> {
                followOwner();
                yield "已开启跟随";
            }
            case "disable_follow" -> {
                disableFollow();
                yield "已关闭跟随";
            }
            case "enable_sneak" -> {
                enableSneak();
                yield "已进入潜行状态";
            }
            case "disable_sneak" -> {
                disableSneak();
                yield "已退出潜行状态";
            }
            case "stay_idle" -> {
                stayIdle();
                yield "已切换为待命模式";
            }
            case "defend_owner" -> {
                defendOwner();
                yield "已切换为战斗模式";
            }
            case "prefer_melee" -> {
                preferMelee();
                yield "已切换为近战偏好";
            }
            case "prefer_ranged" -> {
                preferRanged();
                yield "已切换为远程偏好";
            }
            case "enable_shield" -> {
                enableShield();
                yield "已开启盾牌使用";
            }
            case "disable_shield" -> {
                disableShield();
                yield "已关闭盾牌使用";
            }
            case "equip_sword" -> {
                yield equipSword() ? "已切换主手为剑" : "背包里没有可用的剑，切换失败";
            }
            case "equip_axe" -> {
                yield equipAxe() ? "已切换主手为斧" : "背包里没有可用的斧，切换失败";
            }
            case "equip_bow" -> {
                yield equipBow() ? "已切换主手为弓" : "背包里没有可用的弓，切换失败";
            }
            case "equip_crossbow" -> {
                yield equipCrossbow() ? "已切换主手为弩" : "背包里没有可用的弩，切换失败";
            }
            case "equip_pickaxe" -> {
                yield equipPickaxe() ? "已切换主手为镐" : "背包里没有可用的镐，切换失败";
            }
            case "equip_hoe" -> {
                yield equipHoe() ? "已切换主手为锄头" : "背包里没有可用的锄头，切换失败";
            }
            case "equip_shovel" -> {
                yield equipShovel() ? "已切换主手为铲子" : "背包里没有可用的铲子，切换失败";
            }
            case "combat_defend_owner" -> {
                defendOwner();
                yield "已通过 combat 技能切换为护主战斗模式";
            }
            case "combat_set_weapon_mode" -> {
                String mode = stringArg(arguments, "weapon_mode", buddy.getFightPrefer());
                if ("ranged".equals(mode)) {
                    preferRanged();
                    yield "已通过 combat 技能切换为远程偏好";
                }
                preferMelee();
                yield "已通过 combat 技能切换为近战偏好";
            }
            case "combat_set_shield" -> {
                boolean enabled = booleanArg(arguments, "enabled", buddy.isDefendUseShield());
                buddy.setDefendUseShield(enabled);
                yield enabled ? "已通过 combat 技能开启盾牌策略" : "已通过 combat 技能关闭盾牌策略";
            }
            default -> "未知工具: " + toolName;
        };
    }

    private JsonObject buildTool(String name, String description) {
        return buildTool(name, description, new JsonObject(), new JsonArray());
    }

    private JsonObject buildTool(String name, String description, JsonObject properties, JsonArray required) {
        JsonObject tool = new JsonObject();
        tool.addProperty("type", "function");
        JsonObject function = new JsonObject();
        function.addProperty("name", name);
        function.addProperty("description", description);
        JsonObject parameters = new JsonObject();
        parameters.addProperty("type", "object");
        parameters.add("properties", properties);
        parameters.add("required", required);
        parameters.addProperty("additionalProperties", false);
        function.add("parameters", parameters);
        tool.add("function", function);
        return tool;
    }

    private void appendRegisteredSkillTools(JsonArray tools) {
        Set<String> enabledSkillIds = new LinkedHashSet<>(NpcProfileStore.loadEnabledSkillIds(buddy));
        for (String skillId : enabledSkillIds) {
            SkillModuleDefinition definition = SkillModuleRegistry.get(skillId);
            if (definition == null) {
                continue;
            }
            for (String toolName : definition.tools()) {
                JsonObject tool = buildRegisteredTool(toolName);
                if (tool != null) {
                    tools.add(tool);
                }
            }
        }
    }

    private JsonObject buildRegisteredTool(String toolName) {
        return switch (toolName) {
            case "combat_defend_owner" ->
                    buildTool("combat_defend_owner", "通过 combat 技能切换为护主战斗模式");
            case "combat_set_weapon_mode" -> {
                JsonObject properties = new JsonObject();
                JsonObject mode = new JsonObject();
                mode.addProperty("type", "string");
                JsonArray enumValues = new JsonArray();
                enumValues.add("melee");
                enumValues.add("ranged");
                mode.add("enum", enumValues);
                mode.addProperty("description", "战斗武器偏好，可选 melee 或 ranged");
                properties.add("weapon_mode", mode);
                JsonArray required = new JsonArray();
                required.add("weapon_mode");
                yield buildTool("combat_set_weapon_mode", "通过 combat 技能设置武器偏好", properties, required);
            }
            case "combat_set_shield" -> {
                JsonObject properties = new JsonObject();
                JsonObject enabled = new JsonObject();
                enabled.addProperty("type", "boolean");
                enabled.addProperty("description", "是否启用盾牌策略");
                properties.add("enabled", enabled);
                JsonArray required = new JsonArray();
                required.add("enabled");
                yield buildTool("combat_set_shield", "通过 combat 技能开关盾牌策略", properties, required);
            }
            default -> null;
        };
    }

    private String stringArg(JsonObject arguments, String key, String fallback) {
        JsonElement value = arguments.get(key);
        if (value == null || value.isJsonNull()) {
            return fallback;
        }
        String text = value.getAsString().trim();
        return text.isEmpty() ? fallback : text;
    }

    private boolean booleanArg(JsonObject arguments, String key, boolean fallback) {
        JsonElement value = arguments.get(key);
        if (value == null || value.isJsonNull()) {
            return fallback;
        }
        try {
            return value.getAsBoolean();
        } catch (Exception ignored) {
            return fallback;
        }
    }
}
