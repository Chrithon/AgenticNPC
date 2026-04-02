package site.chrithon.agenticbuddy.command;

import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import site.chrithon.agenticbuddy.AgenticBuddy;
import site.chrithon.agenticbuddy.config.GlobalConfig;
import site.chrithon.agenticbuddy.config.LlmSelector;
import site.chrithon.agenticbuddy.entity.BuddyEntity;
import site.chrithon.agenticbuddy.llm.LLMService;
import site.chrithon.agenticbuddy.skill.BasicSkills;
import site.chrithon.agenticbuddy.kubejs.SkillModuleLoader;
import site.chrithon.agenticbuddy.storage.NpcProfileStore;
import site.chrithon.agenticbuddy.storage.WorkspaceStore;

public class BuddyCommand {
    private static final Map<UUID, WorkspaceSelection> WORKSPACE_SELECTIONS = new ConcurrentHashMap<>();

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("buddy")
            .then(createCommand())
            .then(llmListCommand())
            .then(assignCommand())
            .then(setCommand())
            .then(workspaceCommand())
        );
    }

    private static LiteralArgumentBuilder<CommandSourceStack> createCommand() {
        return Commands.literal("create")
            .then(Commands.argument("name", StringArgumentType.string())
                .then(Commands.argument("selector", StringArgumentType.string())
                    .executes(context -> createBuddy(
                        context.getSource(),
                        StringArgumentType.getString(context, "name"),
                        StringArgumentType.getString(context, "selector")
                    ))
                )
                .then(Commands.argument("provider", StringArgumentType.string())
                    .then(Commands.argument("model", StringArgumentType.greedyString())
                        .executes(context -> createBuddy(
                            context.getSource(),
                            StringArgumentType.getString(context, "name"),
                            StringArgumentType.getString(context, "provider") + "/" + StringArgumentType.getString(context, "model")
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
                .then(Commands.literal("workspace")
                    .then(Commands.literal("bind")
                        .then(Commands.argument("workspace_name", StringArgumentType.string())
                            .suggests(BuddyCommand::suggestWorkspaceNames)
                            .executes(context -> setWorkspaceBind(
                                context.getSource(),
                                StringArgumentType.getString(context, "name"),
                                StringArgumentType.getString(context, "workspace_name")
                            ))
                        )
                    )
                    .then(Commands.literal("unbind")
                        .then(Commands.argument("workspace_name", StringArgumentType.string())
                            .suggests(BuddyCommand::suggestBoundWorkspaceNamesForNpc)
                            .executes(context -> setWorkspaceUnbind(
                                context.getSource(),
                                StringArgumentType.getString(context, "name"),
                                StringArgumentType.getString(context, "workspace_name")
                            ))
                        )
                    )
                    .then(Commands.literal("list")
                        .executes(context -> listNpcWorkspaces(
                            context.getSource(),
                            StringArgumentType.getString(context, "name")
                        ))
                    )
                )
            );
    }

    private static LiteralArgumentBuilder<CommandSourceStack> workspaceCommand() {
        return Commands.literal("workspace")
            .then(Commands.literal("pos1")
                .executes(context -> setWorkspacePos1Current(context.getSource()))
                .then(Commands.argument("x", IntegerArgumentType.integer())
                    .then(Commands.argument("y", IntegerArgumentType.integer())
                        .then(Commands.argument("z", IntegerArgumentType.integer())
                            .executes(context -> setWorkspacePos1(
                                context.getSource(),
                                IntegerArgumentType.getInteger(context, "x"),
                                IntegerArgumentType.getInteger(context, "y"),
                                IntegerArgumentType.getInteger(context, "z")
                            ))
                        )
                    )
                )
            )
            .then(Commands.literal("pos2")
                .executes(context -> setWorkspacePos2Current(context.getSource()))
                .then(Commands.argument("x", IntegerArgumentType.integer())
                    .then(Commands.argument("y", IntegerArgumentType.integer())
                        .then(Commands.argument("z", IntegerArgumentType.integer())
                            .executes(context -> setWorkspacePos2(
                                context.getSource(),
                                IntegerArgumentType.getInteger(context, "x"),
                                IntegerArgumentType.getInteger(context, "y"),
                                IntegerArgumentType.getInteger(context, "z")
                            ))
                        )
                    )
                )
            )
            .then(Commands.literal("reset")
                .executes(context -> clearWorkspaceSelection(context.getSource()))
            )
            .then(Commands.literal("register")
                .then(Commands.argument("workspace_name", StringArgumentType.string())
                    .suggests(BuddyCommand::suggestWorkspaceNames)
                    .executes(context -> registerWorkspace(
                        context.getSource(),
                        StringArgumentType.getString(context, "workspace_name")
                    ))
                )
            )
            .then(Commands.literal("remove")
                .then(Commands.argument("workspace_name", StringArgumentType.string())
                    .suggests(BuddyCommand::suggestWorkspaceNames)
                    .executes(context -> removeWorkspace(
                        context.getSource(),
                        StringArgumentType.getString(context, "workspace_name")
                    ))
                )
            )
            .then(Commands.literal("rename")
                .then(Commands.argument("workspace_name_old", StringArgumentType.string())
                    .suggests(BuddyCommand::suggestWorkspaceNames)
                    .then(Commands.argument("workspace_name_new", StringArgumentType.string())
                        .suggests(BuddyCommand::suggestWorkspaceRenameTargets)
                        .executes(context -> renameWorkspace(
                            context.getSource(),
                            StringArgumentType.getString(context, "workspace_name_old"),
                            StringArgumentType.getString(context, "workspace_name_new")
                        ))
                    )
                )
            )
            .then(Commands.literal("list")
                .executes(context -> listWorkspaces(context.getSource()))
            );
    }

    public static void clearWorkspaceSelection(UUID playerId) {
        WORKSPACE_SELECTIONS.remove(playerId);
    }

    public static void clearAllWorkspaceSelections() {
        WORKSPACE_SELECTIONS.clear();
    }

    private static int createBuddy(CommandSourceStack source, String name, String selectorText) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            int maxAgentsPerPlayer = GlobalConfig.getMaxAgentsPerPlayer();
            if (maxAgentsPerPlayer > 0 && NpcProfileStore.countOwnedNpcProfiles(player) >= maxAgentsPerPlayer) {
                source.sendFailure(Component.literal("创建失败：你最多只能拥有 " + maxAgentsPerPlayer + " 个 Buddy。"));
                return 0;
            }
            String buddyName = sanitizeSelector(name);
            if (!isValidNpcName(buddyName)) {
                source.sendFailure(Component.literal("当前仅支持英文名（字母开头，可含数字、_、-），例如 Steve 或 buddy_01。"));
                return 0;
            }
            String sanitizedSelector = sanitizeSelector(selectorText);
            LlmSelector selector = LlmSelector.parse(sanitizedSelector);
            if (selector == null) {
                source.sendFailure(Component.literal("LLM 参数格式错误，请使用：/buddy create <名字> <服务商/模型>，例如 moonshot/kimi-k2.5"));
                return 0;
            }
            List<String> configuredModels = GlobalConfig.getToolUseModels(selector.provider());
            if (!configuredModels.isEmpty() && !configuredModels.contains(selector.model())) {
                source.sendFailure(Component.literal(
                    "模型未在配置模板中声明: " + selector.asString() +
                    "。可用模型: " + String.join(", ", configuredModels)
                ));
                return 0;
            }
            java.util.Map<String, Object> llmConfig = GlobalConfig.getLlmConfig(selector.provider(), selector.model());
            if (llmConfig == null) {
                source.sendFailure(Component.literal("未找到 LLM 服务商配置: " + selector.provider()));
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
                buddy.setLlmSelector(selector.asString());
                
                player.level().addFreshEntity(buddy);
                NpcProfileStore.ensureNpcDirectory(player, buddy, selector.asString());
                String skillLoadWarning = null;
                try {
                    SkillModuleLoader.loadNpcSkillModules(player.serverLevel(), buddy);
                } catch (Exception e) {
                    AgenticBuddy.LOGGER.error("加载 NPC 技能模块失败: {}", buddyName, e);
                    skillLoadWarning = e.getMessage();
                }
                String warning = skillLoadWarning;
                source.sendSuccess(() -> {
                    if (warning == null || warning.isBlank()) {
                        return Component.literal("成功创建了 Buddy: " + buddyName + " (使用 " + selector.asString() + ")");
                    }
                    return Component.literal("成功创建了 Buddy: " + buddyName + " (使用 " + selector.asString() + ")，但技能模块加载失败: " + warning);
                }, false);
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

    private static CompletableFuture<Suggestions> suggestWorkspaceNames(com.mojang.brigadier.context.CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
        try {
            ServerPlayer player = context.getSource().getPlayerOrException();
            return SharedSuggestionProvider.suggest(WorkspaceStore.listWorkspaceIds(player), builder);
        } catch (Exception e) {
            return builder.buildFuture();
        }
    }

    private static CompletableFuture<Suggestions> suggestWorkspaceRenameTargets(com.mojang.brigadier.context.CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
        try {
            ServerPlayer player = context.getSource().getPlayerOrException();
            List<String> exists = WorkspaceStore.listWorkspaceIds(player);
            String oldName = StringArgumentType.getString(context, "workspace_name_old");
            LinkedHashSet<String> candidates = new LinkedHashSet<>();
            String base = oldName == null ? "" : oldName.trim().toLowerCase();
            if (!base.isEmpty()) {
                candidates.add(base + "_copy");
                candidates.add(base + "_new");
                candidates.add(base + "_v2");
            }
            for (String name : exists) {
                if (!name.equals(base)) {
                    candidates.add(name + "_copy");
                }
            }
            candidates.removeIf(exists::contains);
            return SharedSuggestionProvider.suggest(candidates, builder);
        } catch (Exception e) {
            return builder.buildFuture();
        }
    }

    private static CompletableFuture<Suggestions> suggestBoundWorkspaceNamesForNpc(com.mojang.brigadier.context.CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
        try {
            ServerPlayer player = context.getSource().getPlayerOrException();
            String npcName = StringArgumentType.getString(context, "name");
            BuddyEntity buddy = findBuddy(player, npcName);
            if (buddy == null) {
                return builder.buildFuture();
            }
            return SharedSuggestionProvider.suggest(NpcProfileStore.loadBoundWorkspaceIds(buddy), builder);
        } catch (Exception e) {
            return builder.buildFuture();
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

    private static int setWorkspaceBind(CommandSourceStack source, String name, String workspaceName) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            BuddyEntity buddy = findBuddy(player, name);
            if (buddy == null) {
                source.sendFailure(Component.literal("找不到名为 " + name + " 的 Buddy。"));
                return 0;
            }
            String workspaceId = sanitizeWorkspaceName(workspaceName);
            if (!WorkspaceStore.workspaceExists(player, workspaceId)) {
                source.sendFailure(Component.literal("工作区不存在: " + workspaceId));
                return 0;
            }
            List<String> bound = new ArrayList<>(NpcProfileStore.loadBoundWorkspaceIds(buddy));
            if (bound.contains(workspaceId)) {
                source.sendFailure(Component.literal(name + " 已绑定该工作区: " + workspaceId));
                return 0;
            }
            if (bound.size() >= NpcProfileStore.MAX_BOUND_WORKSPACES) {
                source.sendFailure(Component.literal(name + " 最多只能绑定 " + NpcProfileStore.MAX_BOUND_WORKSPACES + " 个工作点，请先解绑后再试。"));
                return 0;
            }
            bound.add(workspaceId);
            if (!NpcProfileStore.saveBoundWorkspaceIds(buddy, bound)) {
                source.sendFailure(Component.literal("绑定工作区失败：保存 NPC 档案失败。"));
                return 0;
            }
            source.sendSuccess(() -> Component.literal(name + " 已绑定工作区: " + workspaceId), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(Component.literal("绑定工作区失败: " + e.getMessage()));
            return 0;
        }
    }

    private static int setWorkspaceUnbind(CommandSourceStack source, String name, String workspaceName) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            BuddyEntity buddy = findBuddy(player, name);
            if (buddy == null) {
                source.sendFailure(Component.literal("找不到名为 " + name + " 的 Buddy。"));
                return 0;
            }
            String workspaceId = sanitizeWorkspaceName(workspaceName);
            List<String> bound = new ArrayList<>(NpcProfileStore.loadBoundWorkspaceIds(buddy));
            if (!bound.remove(workspaceId)) {
                source.sendFailure(Component.literal(name + " 未绑定该工作区: " + workspaceId));
                return 0;
            }
            if (!NpcProfileStore.saveBoundWorkspaceIds(buddy, bound)) {
                source.sendFailure(Component.literal("解绑工作区失败：保存 NPC 档案失败。"));
                return 0;
            }
            source.sendSuccess(() -> Component.literal(name + " 已解绑工作区: " + workspaceId), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(Component.literal("解绑工作区失败: " + e.getMessage()));
            return 0;
        }
    }

    private static int listNpcWorkspaces(CommandSourceStack source, String name) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            BuddyEntity buddy = findBuddy(player, name);
            if (buddy == null) {
                source.sendFailure(Component.literal("找不到名为 " + name + " 的 Buddy。"));
                return 0;
            }
            List<String> bound = NpcProfileStore.loadBoundWorkspaceIds(buddy);
            if (bound.isEmpty()) {
                source.sendFailure(Component.literal(name + " 当前未绑定任何工作区。"));
                return 0;
            }
            source.sendSuccess(() -> Component.literal(name + " 已绑定工作区: " + String.join(", ", bound)), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(Component.literal("读取 NPC 工作区失败: " + e.getMessage()));
            return 0;
        }
    }

    private static int setWorkspacePos1(CommandSourceStack source, int x, int y, int z) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            UUID playerId = player.getUUID();
            WorkspaceSelection current = WORKSPACE_SELECTIONS.get(playerId);
            BlockPos pos1 = new BlockPos(x, y, z);
            BlockPos pos2 = current == null ? null : current.pos2();
            WORKSPACE_SELECTIONS.put(playerId, new WorkspaceSelection(pos1, pos2));
            source.sendSuccess(() -> Component.literal("已设置工作区 pos1: [" + x + "," + y + "," + z + "]"), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(Component.literal("设置 pos1 失败: " + e.getMessage()));
            return 0;
        }
    }

    private static int setWorkspacePos1Current(CommandSourceStack source) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            BlockPos pos = player.blockPosition();
            return setWorkspacePos1(source, pos.getX(), pos.getY(), pos.getZ());
        } catch (Exception e) {
            source.sendFailure(Component.literal("设置 pos1 失败: " + e.getMessage()));
            return 0;
        }
    }

    private static int setWorkspacePos2(CommandSourceStack source, int x, int y, int z) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            UUID playerId = player.getUUID();
            WorkspaceSelection current = WORKSPACE_SELECTIONS.get(playerId);
            BlockPos pos1 = current == null ? null : current.pos1();
            BlockPos pos2 = new BlockPos(x, y, z);
            WORKSPACE_SELECTIONS.put(playerId, new WorkspaceSelection(pos1, pos2));
            source.sendSuccess(() -> Component.literal("已设置工作区 pos2: [" + x + "," + y + "," + z + "]"), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(Component.literal("设置 pos2 失败: " + e.getMessage()));
            return 0;
        }
    }

    private static int setWorkspacePos2Current(CommandSourceStack source) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            BlockPos pos = player.blockPosition();
            return setWorkspacePos2(source, pos.getX(), pos.getY(), pos.getZ());
        } catch (Exception e) {
            source.sendFailure(Component.literal("设置 pos2 失败: " + e.getMessage()));
            return 0;
        }
    }

    private static int clearWorkspaceSelection(CommandSourceStack source) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            WorkspaceSelection removed = WORKSPACE_SELECTIONS.remove(player.getUUID());
            if (removed == null) {
                source.sendFailure(Component.literal("当前没有已选中的工作区 pos1/pos2。"));
                return 0;
            }
            source.sendSuccess(() -> Component.literal("已清除当前工作区选点（pos1/pos2）。"), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(Component.literal("清除选点失败: " + e.getMessage()));
            return 0;
        }
    }

    private static int registerWorkspace(CommandSourceStack source, String workspaceId) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            WorkspaceSelection selection = WORKSPACE_SELECTIONS.get(player.getUUID());
            if (selection == null || selection.pos1() == null || selection.pos2() == null) {
                source.sendFailure(Component.literal("请先设置 pos1 和 pos2。"));
                return 0;
            }
            boolean existed = WorkspaceStore.workspaceExists(player, workspaceId);
            BlockPos pos1 = selection.pos1();
            BlockPos pos2 = selection.pos2();
            if (Math.abs(pos1.getX() - pos2.getX()) > 1000 || Math.abs(pos1.getZ() - pos2.getZ()) > 1000) {
                throw new IllegalArgumentException("工作区范围过大（X/Z 跨度不能超过 1000）。");
            }
            if (Math.abs(pos1.getY() - pos2.getY()) > 256) {
                throw new IllegalArgumentException("工作区Y轴跨度不能超过256。");
            }
            java.nio.file.Path file = WorkspaceStore.registerWorkspace(player, workspaceId, pos1.getX(), pos1.getY(), pos1.getZ(), pos2.getX(), pos2.getY(), pos2.getZ());
            int minX = Math.min(pos1.getX(), pos2.getX());
            int minY = Math.min(pos1.getY(), pos2.getY());
            int minZ = Math.min(pos1.getZ(), pos2.getZ());
            int maxX = Math.max(pos1.getX(), pos2.getX());
            int maxY = Math.max(pos1.getY(), pos2.getY());
            int maxZ = Math.max(pos1.getZ(), pos2.getZ());
            String action = existed ? "覆盖更新" : "注册";
            source.sendSuccess(() -> Component.literal(
                "已" + action + "工作区 " + workspaceId + "：[" + minX + "," + minY + "," + minZ + "] -> [" + maxX + "," + maxY + "," + maxZ + "]，文件: " + file.getFileName()
            ), false);
            return 1;
        } catch (IllegalArgumentException e) {
            source.sendFailure(Component.literal(e.getMessage()));
            return 0;
        } catch (Exception e) {
            source.sendFailure(Component.literal("注册工作区失败: " + e.getMessage()));
            return 0;
        }
    }

    private static int removeWorkspace(CommandSourceStack source, String workspaceId) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            List<String> boundNpcNames = NpcProfileStore.findNpcNamesBoundToWorkspace(player, workspaceId);
            if (!boundNpcNames.isEmpty()) {
                source.sendFailure(Component.literal(
                    "无法删除：请先解绑所有NPC所属工作区再重试。正在使用的NPC: " + String.join(", ", boundNpcNames)
                ));
                return 0;
            }
            if (!WorkspaceStore.removeWorkspace(player, workspaceId)) {
                source.sendFailure(Component.literal("删除失败：工作区不存在或名称非法。"));
                return 0;
            }
            source.sendSuccess(() -> Component.literal("已删除工作区: " + workspaceId), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(Component.literal("删除工作区失败: " + e.getMessage()));
            return 0;
        }
    }

    private static int renameWorkspace(CommandSourceStack source, String oldWorkspaceId, String newWorkspaceId) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            String oldId = sanitizeWorkspaceName(oldWorkspaceId);
            String newId = sanitizeWorkspaceName(newWorkspaceId);
            if (oldId.equals(newId)) {
                source.sendFailure(Component.literal("更名失败：新旧工作区名称相同，无需修改。"));
                return 0;
            }
            if (!WorkspaceStore.renameWorkspace(player, oldWorkspaceId, newWorkspaceId)) {
                source.sendFailure(Component.literal("更名失败：旧名称不存在、新名称已存在，或名称非法。"));
                return 0;
            }
            int syncedNpcCount = NpcProfileStore.renameWorkspaceBindingForOwner(player, oldId, newId);
            source.sendSuccess(() -> Component.literal("工作区已更名: " + oldWorkspaceId + " -> " + newWorkspaceId + "，已同步 " + syncedNpcCount + " 个NPC绑定"), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(Component.literal("更名工作区失败: " + e.getMessage()));
            return 0;
        }
    }

    private static int listWorkspaces(CommandSourceStack source) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            List<String> ids = WorkspaceStore.listWorkspaceIds(player);
            if (ids.isEmpty()) {
                source.sendFailure(Component.literal("当前还没有已注册工作区。"));
                return 0;
            }
            source.sendSuccess(() -> Component.literal("已注册工作区: " + String.join(", ", ids)), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(Component.literal("读取工作区列表失败: " + e.getMessage()));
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

    private static String sanitizeWorkspaceName(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().toLowerCase();
    }

    private static final record WorkspaceSelection(BlockPos pos1, BlockPos pos2) {
    }
}
