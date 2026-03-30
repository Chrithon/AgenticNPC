package site.chrithon.agenticbuddy.command;

import java.util.List;
import java.util.Map;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import site.chrithon.agenticbuddy.AgenticBuddy;
import site.chrithon.agenticbuddy.config.GlobalConfig;
import site.chrithon.agenticbuddy.entity.BuddyEntity;
import site.chrithon.agenticbuddy.llm.LLMService;
import site.chrithon.agenticbuddy.skill.BasicSkills;
import site.chrithon.agenticbuddy.storage.NpcProfileStore;

public class BuddyCommand {
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("buddy")
            .then(createCommand())
            .then(llmListCommand())
            .then(assignCommand())
            .then(setCommand())
        );
    }

    private static LiteralArgumentBuilder<CommandSourceStack> createCommand() {
        return Commands.literal("create")
            .then(Commands.argument("name", StringArgumentType.string())
                .then(Commands.argument("provider", StringArgumentType.string())
                    .then(Commands.argument("model", StringArgumentType.greedyString())
                        .executes(context -> createBuddy(
                            context.getSource(),
                            StringArgumentType.getString(context, "name"),
                            StringArgumentType.getString(context, "provider"),
                            StringArgumentType.getString(context, "model")
                        ))
                    )
                )
            );
    }

    private static LiteralArgumentBuilder<CommandSourceStack> llmListCommand() {
        return Commands.literal("llm-list")
            .then(Commands.argument("provider", StringArgumentType.string())
                .executes(context -> listLlmModels(
                    context.getSource(),
                    StringArgumentType.getString(context, "provider")
                ))
            );
    }

    private static LiteralArgumentBuilder<CommandSourceStack> assignCommand() {
        return Commands.literal("assign")
            .then(Commands.argument("name", StringArgumentType.string())
                .then(Commands.argument("task", StringArgumentType.string())
                    .executes(context -> assignTask(
                        context.getSource(),
                        StringArgumentType.getString(context, "name"),
                        StringArgumentType.getString(context, "task")
                    ))
                )
            );
    }

    private static LiteralArgumentBuilder<CommandSourceStack> setCommand() {
        return Commands.literal("set")
            .then(Commands.argument("name", StringArgumentType.string())
                .then(Commands.literal("fight_prefer")
                    .then(Commands.argument("mode", StringArgumentType.string())
                        .executes(context -> setFightPrefer(
                            context.getSource(),
                            StringArgumentType.getString(context, "name"),
                            StringArgumentType.getString(context, "mode")
                        ))
                    )
                )
                .then(Commands.literal("follow")
                    .then(Commands.argument("state", StringArgumentType.string())
                        .executes(context -> setFollow(
                            context.getSource(),
                            StringArgumentType.getString(context, "name"),
                            StringArgumentType.getString(context, "state")
                        ))
                    )
                )
                .then(Commands.literal("sneak")
                    .then(Commands.argument("state", StringArgumentType.string())
                        .executes(context -> setSneak(
                            context.getSource(),
                            StringArgumentType.getString(context, "name"),
                            StringArgumentType.getString(context, "state")
                        ))
                    )
                )
                .then(Commands.literal("unequip")
                    .then(Commands.argument("slot", StringArgumentType.string())
                        .executes(context -> setUnequip(
                            context.getSource(),
                            StringArgumentType.getString(context, "name"),
                            StringArgumentType.getString(context, "slot")
                        ))
                    )
                )
                .then(Commands.literal("reequip")
                    .then(Commands.argument("slot", StringArgumentType.string())
                        .executes(context -> setReequip(
                            context.getSource(),
                            StringArgumentType.getString(context, "name"),
                            StringArgumentType.getString(context, "slot")
                        ))
                    )
                )
            );
    }

    private static int createBuddy(CommandSourceStack source, String name, String provider, String model) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            String buddyName = sanitizeSelector(name);
            if (!isValidNpcName(buddyName)) {
                source.sendFailure(Component.literal("当前仅支持英文名（字母开头，可含数字、_、-），例如 Steve 或 buddy_01。"));
                return 0;
            }
            String providerId = sanitizeSelector(provider);
            String modelId = sanitizeSelector(model);
            if (providerId.isEmpty() || modelId.isEmpty()) {
                source.sendFailure(Component.literal("LLM 参数格式错误，请使用：/buddy create <名字> <服务商> <模型>"));
                return 0;
            }
            List<String> configuredModels = GlobalConfig.getToolUseModels(providerId);
            if (!configuredModels.isEmpty() && !configuredModels.contains(modelId)) {
                source.sendFailure(Component.literal(
                    "模型未在配置模板中声明: " + providerId + "/" + modelId +
                    "。可用模型: " + String.join(", ", configuredModels)
                ));
                return 0;
            }
            java.util.Map<String, Object> llmConfig = GlobalConfig.getLlmConfig(providerId, modelId);
            if (llmConfig == null) {
                source.sendFailure(Component.literal("未找到 LLM 服务商配置: " + providerId));
                return 0;
            }

            BuddyEntity buddy = AgenticBuddy.BUDDY_ENTITY.get().create(player.level());
            if (buddy != null) {
                buddy.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
                buddy.setBuddyName(buddyName);
                buddy.tame(player);
                buddy.setOwnerUUID(player.getUUID());
                buddy.setTame(true, true);
                
                // Initialize LLM Service from Config
                BasicSkills skills = new BasicSkills(buddy);
                buddy.setLlmService(LLMService.createFromConfig(llmConfig, skills));
                buddy.setLlmSelector(providerId + "/" + modelId);
                
                player.level().addFreshEntity(buddy);
                NpcProfileStore.ensureNpcDirectory(player, buddy, providerId + "/" + modelId);
                source.sendSuccess(() -> Component.literal("成功创建了 Buddy: " + buddyName + " (使用 " + providerId + "/" + modelId + ")"), false);
            }
        } catch (Exception e) {
            source.sendFailure(Component.literal("创建 Buddy 失败: " + e.getMessage()));
        }
        return 1;
    }

    private static int listLlmModels(CommandSourceStack source, String provider) {
        Map<String, Object> providerConfig = GlobalConfig.getLlmConfig(provider);
        if (providerConfig == null) {
            source.sendFailure(Component.literal("未找到服务商配置: " + provider));
            return 0;
        }
        List<String> models = GlobalConfig.getToolUseModels(provider);
        if (models.isEmpty()) {
            String model = String.valueOf(providerConfig.getOrDefault("model", "")).trim();
            if (!model.isEmpty()) {
                source.sendSuccess(() -> Component.literal("可用模型[" + provider + "]: " + model), false);
                return 1;
            }
            source.sendFailure(Component.literal("服务商未配置 model 或 tool_models: " + provider));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("可用模型[" + provider + "]: " + String.join(", ", models)), false);
        return 1;
    }
    
    private static int assignTask(CommandSourceStack source, String name, String task) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            BuddyEntity buddy = findBuddy(player, name);
            
            if (buddy != null) {
                String upperTask = task.toUpperCase();
                if ("IDLE".equals(upperTask)) {
                    buddy.setActivity("IDLE");
                    source.sendSuccess(() -> Component.literal(name + " 的模式已更改为: IDLE"), false);
                } else if ("FIGHT".equals(upperTask)) {
                    buddy.setActivity("FIGHT");
                    source.sendSuccess(() -> Component.literal(name + " 的模式已更改为: FIGHT"), false);
                } else {
                    source.sendFailure(Component.literal("未知任务。支持: IDLE, FIGHT（跟随请用 /buddy set <NPC> follow on/off）"));
                }
            } else {
                source.sendFailure(Component.literal("找不到名为 " + name + " 的 Buddy。"));
            }
        } catch (Exception e) {
            source.sendFailure(Component.literal("分配任务失败: " + e.getMessage()));
        }
        return 1;
    }

    private static int setFollow(CommandSourceStack source, String name, String state) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            BuddyEntity buddy = findBuddy(player, name);
            if (buddy == null) {
                source.sendFailure(Component.literal("找不到名为 " + name + " 的 Buddy。"));
                return 0;
            }
            String value = state == null ? "" : state.trim().toLowerCase();
            if (!List.of("on", "off", "true", "false").contains(value)) {
                source.sendFailure(Component.literal("follow 仅支持 on/off。"));
                return 0;
            }
            boolean enabled = "on".equals(value) || "true".equals(value);
            buddy.setFollowEnabled(enabled);
            source.sendSuccess(() -> Component.literal(name + " 跟随已" + (enabled ? "开启" : "关闭")), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(Component.literal("设置 follow 失败: " + e.getMessage()));
            return 0;
        }
    }

    private static int setSneak(CommandSourceStack source, String name, String state) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            BuddyEntity buddy = findBuddy(player, name);
            if (buddy == null) {
                source.sendFailure(Component.literal("找不到名为 " + name + " 的 Buddy。"));
                return 0;
            }
            String value = state == null ? "" : state.trim().toLowerCase();
            if (!List.of("on", "off", "true", "false").contains(value)) {
                source.sendFailure(Component.literal("sneak 仅支持 on/off。"));
                return 0;
            }
            boolean enabled = "on".equals(value) || "true".equals(value);
            buddy.setSneakEnabled(enabled);
            source.sendSuccess(() -> Component.literal(name + " 潜行已" + (enabled ? "开启" : "关闭")), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(Component.literal("设置 sneak 失败: " + e.getMessage()));
            return 0;
        }
    }

    private static int setFightPrefer(CommandSourceStack source, String name, String mode) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            BuddyEntity buddy = findBuddy(player, name);
            if (buddy == null) {
                source.sendFailure(Component.literal("找不到名为 " + name + " 的 Buddy。"));
                return 0;
            }
            String normalized = mode == null ? "" : mode.trim().toLowerCase();
            if (!"melee".equals(normalized) && !"ranged".equals(normalized)) {
                source.sendFailure(Component.literal("fight_prefer 仅支持 melee 或 ranged。"));
                return 0;
            }
            buddy.setFightPrefer(normalized);
            source.sendSuccess(() -> Component.literal(name + " 的 fight_prefer 已设置为: " + normalized), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(Component.literal("设置 fight_prefer 失败: " + e.getMessage()));
            return 0;
        }
    }

    private static int setUnequip(CommandSourceStack source, String name, String slot) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            BuddyEntity buddy = findBuddy(player, name);
            if (buddy == null) {
                source.sendFailure(Component.literal("找不到名为 " + name + " 的 Buddy。"));
                return 0;
            }
            if (!buddy.unequipByCommand(slot)) {
                source.sendFailure(Component.literal("unequip 槽位无效，支持：main/off/head/chest/legs/feet/all"));
                return 0;
            }
            source.sendSuccess(() -> Component.literal(name + " 已脱下槽位: " + slot + "（装备已回背包）"), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(Component.literal("unequip 执行失败: " + e.getMessage()));
            return 0;
        }
    }

    private static int setReequip(CommandSourceStack source, String name, String slot) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            BuddyEntity buddy = findBuddy(player, name);
            if (buddy == null) {
                source.sendFailure(Component.literal("找不到名为 " + name + " 的 Buddy。"));
                return 0;
            }
            if (!buddy.reenableAutoWear(slot)) {
                source.sendFailure(Component.literal("reequip 槽位无效或未被锁定，支持：main/off/head/chest/legs/feet/all"));
                return 0;
            }
            source.sendSuccess(() -> Component.literal(name + " 已重新启用自动穿戴: " + slot), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(Component.literal("reequip 执行失败: " + e.getMessage()));
            return 0;
        }
    }

    private static BuddyEntity findBuddy(ServerPlayer player, String name) {
        AABB searchBox = player.getBoundingBox().inflate(128.0);
        List<BuddyEntity> buddies = player.level().getEntitiesOfClass(BuddyEntity.class, searchBox);

        for (BuddyEntity b : buddies) {
            if (b.getBuddyName().equalsIgnoreCase(name) && b.isOwnedBy(player)) {
                return b;
            }
        }

        for (BuddyEntity b : buddies) {
            if (b.getBuddyName().equalsIgnoreCase(name)) {
                return b;
            }
        }

        return null;
    }

    private static String sanitizeSelector(String value) {
        if (value == null) {
            return "";
        }
        String cleaned = value.replace('　', ' ').trim();
        while (!cleaned.isEmpty() && isTrailingNoise(cleaned.charAt(cleaned.length() - 1))) {
            cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
        }
        return cleaned;
    }

    private static boolean isTrailingNoise(char c) {
        return c == ',' || c == '，' || c == '。' || c == '!' || c == '！' || c == ';' || c == '；'
            || c == ')' || c == '）' || c == ']' || c == '】' || c == '>' || c == '"' || c == '”'
            || c == '\'' || c == '’';
    }

    private static boolean isValidNpcName(String value) {
        return value != null && value.matches("^[A-Za-z][A-Za-z0-9_-]{0,31}$");
    }
}
