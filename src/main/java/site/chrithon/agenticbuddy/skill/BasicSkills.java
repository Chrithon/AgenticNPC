package site.chrithon.agenticbuddy.skill;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import site.chrithon.agenticbuddy.entity.BuddyEntity;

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

    public JsonArray toolDefinitions() {
        JsonArray tools = new JsonArray();
        tools.add(buildTool("follow_owner", "让智能体跟随主人"));
        tools.add(buildTool("disable_follow", "关闭跟随主人"));
        tools.add(buildTool("enable_sneak", "让智能体进入潜行状态"));
        tools.add(buildTool("disable_sneak", "让智能体退出潜行状态"));
        tools.add(buildTool("stay_idle", "让智能体原地待命"));
        tools.add(buildTool("defend_owner", "让智能体进入战斗模式，保护主人"));
        tools.add(buildTool("prefer_melee", "切换为近战偏好，只使用近战武器"));
        tools.add(buildTool("prefer_ranged", "切换为远程偏好，优先使用远程武器"));
        tools.add(buildTool("enable_shield", "开启防御时使用盾牌"));
        tools.add(buildTool("disable_shield", "关闭防御时使用盾牌"));
        tools.add(buildTool("equip_sword", "立刻把主手切换为剑（如果背包里有）"));
        tools.add(buildTool("equip_axe", "立刻把主手切换为斧（如果背包里有）"));
        tools.add(buildTool("equip_bow", "立刻把主手切换为弓（如果背包里有）"));
        tools.add(buildTool("equip_crossbow", "立刻把主手切换为弩（如果背包里有）"));
        return tools;
    }

    public String invoke(String toolName) {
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
            default -> "未知工具: " + toolName;
        };
    }

    private JsonObject buildTool(String name, String description) {
        JsonObject tool = new JsonObject();
        tool.addProperty("type", "function");
        JsonObject function = new JsonObject();
        function.addProperty("name", name);
        function.addProperty("description", description);
        JsonObject parameters = new JsonObject();
        parameters.addProperty("type", "object");
        parameters.add("properties", new JsonObject());
        parameters.add("required", new JsonArray());
        parameters.addProperty("additionalProperties", false);
        function.add("parameters", parameters);
        tool.add("function", function);
        return tool;
    }
}
