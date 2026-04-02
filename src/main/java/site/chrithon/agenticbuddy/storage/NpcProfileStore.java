package site.chrithon.agenticbuddy.storage;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardCopyOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.Stream;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import site.chrithon.agenticbuddy.AgenticBuddy;
import site.chrithon.agenticbuddy.entity.BuddyEntity;
import site.chrithon.agenticbuddy.skill.SkillModuleRegistry;
import site.chrithon.agenticbuddy.skill.SkillResolutionResult;

public class NpcProfileStore {
    public static final int MAX_BOUND_WORKSPACES = 3;
    private static final String NPC_TEMPLATE_PATH = "/templates/npc.yaml";
    private static final String MEMORY_TEMPLATE_PATH = "/templates/memory.md";
    private static final String SKILLS_TEMPLATE_PATH = "/templates/skills.yaml";
    private static final String CORE_SKILL_MD_TEMPLATE_PATH = "/templates/skills/core/skill.md";
    private static final String CORE_SKILL_JS_TEMPLATE_PATH = "/templates/skills/core/skill.js";
    private static final String COMBAT_SKILL_MD_TEMPLATE_PATH = "/templates/skills/combat/skill.md";
    private static final String COMBAT_SKILL_JS_TEMPLATE_PATH = "/templates/skills/combat/skill.js";

    public static Path ensureNpcDirectory(ServerPlayer player, BuddyEntity buddy, String provider) {
        try {
            Path worldRoot = player.getServer().getWorldPath(LevelResource.ROOT);
            Path base = worldRoot.resolve("agenticbuddy");
            String folderName = sanitize(buddy.getBuddyName()) + "-" + buddy.getUUID();
            Path npcDir = base.resolve(folderName);

            Files.createDirectories(npcDir);
            writeIfAbsent(npcDir.resolve("npc.yaml"), buildNpcYaml(player, buddy, provider));
            writeIfAbsent(npcDir.resolve("memory.md"), loadTemplate(MEMORY_TEMPLATE_PATH, ""));
            writeIfAbsent(npcDir.resolve("skills.yaml"), loadTemplate(SKILLS_TEMPLATE_PATH, """
                    enabled:
                      - core
                      - combat
                    """));
            initializeSkillModules(npcDir);
            writeIfAbsent(npcDir.resolve("inventory.yaml"), """
                    main_hand: ""
                    tool_history: []
                    """);
            return npcDir;
        } catch (Exception e) {
            throw new RuntimeException("初始化 NPC 配置目录失败: " + e.getMessage(), e);
        }
    }

    public static void updateNpcRuntimeState(BuddyEntity buddy) {
        if (!(buddy.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        try {
            Path npcDir = getNpcDir(serverLevel, buddy);
            Files.createDirectories(npcDir);
            Files.writeString(npcDir.resolve("inventory.yaml"), buildInventoryYaml(buddy), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
    }

    public static Path getNpcDirectory(ServerLevel level, BuddyEntity buddy) {
        return getNpcDir(level, buddy);
    }

    public static List<String> loadEnabledSkillIds(BuddyEntity buddy) {
        try {
            if (!(buddy.level() instanceof ServerLevel serverLevel)) {
                return List.of();
            }
            Path file = getNpcDir(serverLevel, buddy).resolve("skills.yaml");
            if (!Files.exists(file)) {
                return List.of();
            }
            List<String> enabled = new ArrayList<>();
            boolean enabledSection = false;
            for (String rawLine : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String trimmed = rawLine.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                if ("enabled:".equals(trimmed)) {
                    enabledSection = true;
                    continue;
                }
                if (!enabledSection) {
                    continue;
                }
                if (!trimmed.startsWith("- ")) {
                    if (!enabled.isEmpty()) {
                        break;
                    }
                    continue;
                }
                String value = trimmed.substring(2).trim();
                if (!value.isEmpty()) {
                    enabled.add(value);
                }
            }
            SkillResolutionResult resolution = SkillModuleRegistry.resolveEnabledSkillsDetailed(enabled);
            if (!resolution.missingPrerequisites().isEmpty()) {
                AgenticBuddy.LOGGER.warn(
                        "Buddy [{}] skipped skills because prerequisites are missing: {}",
                        buddy.getBuddyName(),
                        resolution.missingPrerequisites()
                );
            }
            return resolution.enabledSkills();
        } catch (Exception e) {
            return List.of();
        }
    }

    public static List<String> findNpcNamesBoundToWorkspace(ServerPlayer player, String workspaceId) {
        try {
            String target = normalizeWorkspaceId(workspaceId);
            if (target.isEmpty()) {
                return List.of();
            }
            Path worldRoot = player.getServer().getWorldPath(LevelResource.ROOT);
            Path base = worldRoot.resolve("agenticbuddy");
            if (!Files.isDirectory(base)) {
                return List.of();
            }
            List<String> names = new ArrayList<>();
            try (Stream<Path> stream = Files.list(base)) {
                List<Path> npcDirs = stream.filter(Files::isDirectory).toList();
                for (Path npcDir : npcDirs) {
                    Path npcYaml = npcDir.resolve("npc.yaml");
                    if (!Files.isRegularFile(npcYaml)) {
                        continue;
                    }
                    String ownerUuid = "";
                    String npcName = "";
                    List<String> lines = Files.readAllLines(npcYaml, StandardCharsets.UTF_8);
                    for (String line : lines) {
                        String trimmed = line.trim();
                        if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                            continue;
                        }
                        if (ownerUuid.isEmpty() && trimmed.startsWith("owner_uuid:")) {
                            ownerUuid = normalizeYamlValue(trimmed.substring("owner_uuid:".length()));
                            continue;
                        }
                        if (npcName.isEmpty() && trimmed.startsWith("name:")) {
                            npcName = normalizeYamlValue(trimmed.substring("name:".length()));
                        }
                    }
                    if (!player.getUUID().toString().equalsIgnoreCase(ownerUuid)) {
                        continue;
                    }
                    if (!parseBoundWorkspaceIds(lines).contains(target)) {
                        continue;
                    }
                    names.add(npcName.isEmpty() ? npcDir.getFileName().toString() : npcName);
                }
            }
            return names;
        } catch (Exception e) {
            return List.of();
        }
    }

    public static int countOwnedNpcProfiles(ServerPlayer player) {
        try {
            Path worldRoot = player.getServer().getWorldPath(LevelResource.ROOT);
            Path base = worldRoot.resolve("agenticbuddy");
            if (!Files.isDirectory(base)) {
                return 0;
            }
            int count = 0;
            try (Stream<Path> stream = Files.list(base)) {
                List<Path> npcDirs = stream.filter(Files::isDirectory).toList();
                for (Path npcDir : npcDirs) {
                    Path npcYaml = npcDir.resolve("npc.yaml");
                    if (!Files.isRegularFile(npcYaml)) {
                        continue;
                    }
                    for (String line : Files.readAllLines(npcYaml, StandardCharsets.UTF_8)) {
                        String trimmed = line.trim();
                        if (trimmed.startsWith("owner_uuid:")) {
                            String ownerUuid = normalizeYamlValue(trimmed.substring("owner_uuid:".length()));
                            if (player.getUUID().toString().equalsIgnoreCase(ownerUuid)) {
                                count++;
                            }
                            break;
                        }
                    }
                }
            }
            return count;
        } catch (Exception e) {
            return 0;
        }
    }

    public static List<String> loadBoundWorkspaceIds(BuddyEntity buddy) {
        try {
            if (!(buddy.level() instanceof ServerLevel serverLevel)) {
                return List.of();
            }
            Path file = getNpcDir(serverLevel, buddy).resolve("npc.yaml");
            if (!Files.exists(file)) {
                return List.of();
            }
            return parseBoundWorkspaceIds(Files.readAllLines(file, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return List.of();
        }
    }

    public static boolean saveBoundWorkspaceIds(BuddyEntity buddy, List<String> workspaceIds) {
        try {
            if (!(buddy.level() instanceof ServerLevel serverLevel)) {
                return false;
            }
            Path file = getNpcDir(serverLevel, buddy).resolve("npc.yaml");
            if (!Files.exists(file)) {
                return false;
            }
            return saveBoundWorkspaceIds(file, workspaceIds);
        } catch (Exception e) {
            return false;
        }
    }

    public static int renameWorkspaceBindingForOwner(ServerPlayer player, String oldWorkspaceId, String newWorkspaceId) {
        try {
            String oldId = normalizeWorkspaceId(oldWorkspaceId);
            String newId = normalizeWorkspaceId(newWorkspaceId);
            if (oldId.isEmpty() || newId.isEmpty() || oldId.equals(newId)) {
                return 0;
            }
            Path worldRoot = player.getServer().getWorldPath(LevelResource.ROOT);
            Path base = worldRoot.resolve("agenticbuddy");
            if (!Files.isDirectory(base)) {
                return 0;
            }
            int updated = 0;
            try (Stream<Path> stream = Files.list(base)) {
                List<Path> npcDirs = stream.filter(Files::isDirectory).toList();
                for (Path npcDir : npcDirs) {
                    Path npcYaml = npcDir.resolve("npc.yaml");
                    if (!Files.isRegularFile(npcYaml)) {
                        continue;
                    }
                    String ownerUuid = "";
                    List<String> lines = Files.readAllLines(npcYaml, StandardCharsets.UTF_8);
                    for (String line : lines) {
                        String trimmed = line.trim();
                        if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                            continue;
                        }
                        if (trimmed.startsWith("owner_uuid:")) {
                            ownerUuid = normalizeYamlValue(trimmed.substring("owner_uuid:".length()));
                            break;
                        }
                    }
                    if (!player.getUUID().toString().equalsIgnoreCase(ownerUuid)) {
                        continue;
                    }
                    List<String> bound = parseBoundWorkspaceIds(lines);
                    if (!bound.contains(oldId)) {
                        continue;
                    }
                    List<String> renamed = new ArrayList<>();
                    for (String id : bound) {
                        renamed.add(id.equals(oldId) ? newId : id);
                    }
                    if (saveBoundWorkspaceIds(npcYaml, renamed)) {
                        updated++;
                    }
                }
            }
            return updated;
        } catch (Exception e) {
            return 0;
        }
    }

    private static void writeIfAbsent(Path file, String content) throws Exception {
        if (!Files.exists(file)) {
            Files.writeString(file, content, StandardCharsets.UTF_8);
        }
    }

    private static void initializeSkillModules(Path npcDir) throws Exception {
        Path skillsDir = npcDir.resolve("skills");
        Path coreDir = skillsDir.resolve("core");
        Path combatDir = skillsDir.resolve("combat");
        Files.createDirectories(coreDir);
        Files.createDirectories(combatDir);
        writeIfAbsent(coreDir.resolve("skill.md"), loadTemplate(CORE_SKILL_MD_TEMPLATE_PATH, """
                id: core
                version: 1.0.0
                extends: builtin:core
                prerequisites: []
                entry: skill.js
                title: 核心技能
                summary: 基于内置 core 技能扩展跟随、待命、潜行与基础武器切换能力。
                tools:
                  - follow_owner
                  - disable_follow
                  - enable_sneak
                  - disable_sneak
                  - stay_idle
                  - equip_sword
                  - equip_axe
                  - equip_bow
                  - equip_crossbow
                  - equip_pickaxe
                  - equip_hoe
                  - equip_shovel
                config: {}
                """));
        writeIfAbsent(coreDir.resolve("skill.js"), loadTemplate(CORE_SKILL_JS_TEMPLATE_PATH, """
                AgenticBuddy.registerBuiltinSkill("core", {
                  title: "核心技能"
                })
                """));
        writeIfAbsent(combatDir.resolve("skill.md"), loadTemplate(COMBAT_SKILL_MD_TEMPLATE_PATH, """
                id: combat
                version: 1.0.0
                extends: builtin:combat
                prerequisites:
                  - core
                entry: skill.js
                title: 战斗技能
                summary: 基于内置 combat 技能扩展护主、防御、武器偏好与盾牌策略。
                tools:
                  - combat_defend_owner
                  - combat_set_weapon_mode
                  - combat_set_shield
                config:
                  weapon_mode: melee
                  shield_enabled: true
                """));
        writeIfAbsent(combatDir.resolve("skill.js"), loadTemplate(COMBAT_SKILL_JS_TEMPLATE_PATH, """
                AgenticBuddy.registerBuiltinSkill("combat", {
                  title: "战斗技能",
                  buildPlan(ctx) {
                    if (ctx.intent === "defend_owner") {
                      return [
                        { action: "equip_best_weapon" },
                        { action: "defend_owner" }
                      ]
                    }
                    return []
                  }
                })
                """));
    }

    private static String sanitize(String value) {
        String v = value == null ? "npc" : value.trim();
        if (v.isEmpty()) {
            v = "npc";
        }
        return v.replaceAll("[^\\p{IsAlphabetic}\\p{IsDigit}_-]", "_");
    }

    private static String buildNpcYaml(ServerPlayer player, BuddyEntity buddy, String provider) {
        String template = loadTemplate(NPC_TEMPLATE_PATH, """
                name: "{{name}}"
                uuid: "{{uuid}}"
                owner_uuid: "{{owner_uuid}}"
                provider: "{{provider}}"
                activity: "{{activity}}"
                created_at: "{{created_at}}"
                bindings:
                  workspaces: []
                """);
        return template
                .replace("{{name}}", buddy.getBuddyName())
                .replace("{{uuid}}", buddy.getUUID().toString())
                .replace("{{owner_uuid}}", player.getUUID().toString())
                .replace("{{provider}}", provider)
                .replace("{{activity}}", buddy.getActivity())
                .replace("{{created_at}}", Instant.now().toString());
    }

    private static Path getNpcDir(ServerLevel level, BuddyEntity buddy) {
        Path worldRoot = level.getServer().getWorldPath(LevelResource.ROOT);
        Path base = worldRoot.resolve("agenticbuddy");
        String folderName = sanitize(buddy.getBuddyName()) + "-" + buddy.getUUID();
        return base.resolve(folderName);
    }

    private static String buildInventoryYaml(BuddyEntity buddy) {
        String mainHand = stackId(buddy.getMainHandItem());
        String offHand = stackId(buddy.getOffhandItem());
        String head = stackId(buddy.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD));
        String chest = stackId(buddy.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST));
        String legs = stackId(buddy.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.LEGS));
        String feet = stackId(buddy.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET));
        List<String> history = buddy.getToolBackpack();
        List<String> backpack = buddy.getBackpackContents();
        StringBuilder builder = new StringBuilder();
        builder.append("mode: \"").append(buddy.getActivity()).append("\"\n");
        builder.append("follow_enabled: ").append(buddy.isFollowEnabled()).append("\n");
        builder.append("sneak_enabled: ").append(buddy.isSneakEnabled()).append("\n");
        builder.append("fight_prefer: \"").append(buddy.getFightPrefer()).append("\"\n");
        builder.append("defend_use_shield: ").append(buddy.isDefendUseShield()).append("\n");
        builder.append("main_hand: \"").append(mainHand).append("\"\n");
        builder.append("off_hand: \"").append(offHand).append("\"\n");
        builder.append("armor:\n");
        builder.append("  head: \"").append(head).append("\"\n");
        builder.append("  chest: \"").append(chest).append("\"\n");
        builder.append("  legs: \"").append(legs).append("\"\n");
        builder.append("  feet: \"").append(feet).append("\"\n");
        builder.append("tool_history:\n");
        if (history.isEmpty()) {
            builder.append("  []\n");
        } else {
            for (String item : history) {
                builder.append("  - \"").append(item).append("\"\n");
            }
        }
        builder.append("backpack:\n");
        if (backpack.isEmpty()) {
            builder.append("  []\n");
        } else {
            for (String item : backpack) {
                builder.append("  - \"").append(item).append("\"\n");
            }
        }
        return builder.toString();
    }

    private static String stackId(net.minecraft.world.item.ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return "";
        }
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private static String loadTemplate(String resourcePath, String fallback) {
        try (InputStream stream = NpcProfileStore.class.getResourceAsStream(resourcePath)) {
            if (stream == null) {
                return fallback;
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return fallback;
        }
    }

    private static String normalizeYamlValue(String value) {
        if (value == null) {
            return "";
        }
        String normalized = value.trim();
        if (normalized.startsWith("\"") && normalized.endsWith("\"") && normalized.length() >= 2) {
            normalized = normalized.substring(1, normalized.length() - 1);
        }
        if (normalized.startsWith("'") && normalized.endsWith("'") && normalized.length() >= 2) {
            normalized = normalized.substring(1, normalized.length() - 1);
        }
        return normalized.trim();
    }

    private static String normalizeWorkspaceId(String value) {
        return normalizeYamlValue(value).toLowerCase();
    }

    private static boolean saveBoundWorkspaceIds(Path file, List<String> workspaceIds) {
        try {
            List<String> normalized = normalizeWorkspaceIds(workspaceIds);
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            List<String> rewritten = new ArrayList<>();
            boolean skippingBindings = false;
            for (String line : lines) {
                String trimmed = line.trim();
                boolean topLevel = !line.startsWith(" ") && !line.startsWith("\t");
                if (skippingBindings) {
                    if (topLevel) {
                        skippingBindings = false;
                    } else {
                        continue;
                    }
                }
                if (topLevel && "bindings:".equals(trimmed)) {
                    skippingBindings = true;
                    continue;
                }
                if (topLevel && (trimmed.startsWith("workspace:") || trimmed.startsWith("workspace_id:"))) {
                    continue;
                }
                rewritten.add(line);
            }
            while (!rewritten.isEmpty() && rewritten.get(rewritten.size() - 1).trim().isEmpty()) {
                rewritten.remove(rewritten.size() - 1);
            }
            rewritten.add("bindings:");
            if (normalized.isEmpty()) {
                rewritten.add("  workspaces: []");
            } else {
                rewritten.add("  workspaces:");
                for (String id : normalized) {
                    rewritten.add("    - \"" + id + "\"");
                }
            }
            writeFileSafely(file, String.join("\n", rewritten) + "\n");
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void writeFileSafely(Path targetFile, String content) throws Exception {
        Path directory = targetFile.getParent();
        if (directory == null) {
            directory = targetFile.toAbsolutePath().getParent();
        }
        if (directory == null) {
            throw new IllegalStateException("无法确定目标文件目录: " + targetFile);
        }
        Files.createDirectories(directory);
        Path tempFile = Files.createTempFile(directory, targetFile.getFileName().toString(), ".tmp");
        Path backupFile = directory.resolve(targetFile.getFileName().toString() + ".bak");
        boolean hadOriginal = Files.exists(targetFile);
        try {
            if (hadOriginal) {
                Files.copy(targetFile, backupFile, StandardCopyOption.REPLACE_EXISTING);
            }
            Files.writeString(tempFile, content, StandardCharsets.UTF_8);
            try {
                Files.move(tempFile, targetFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception atomicMoveError) {
                AgenticBuddy.LOGGER.warn("原子写入失败，回退为普通替换写入: {}", targetFile, atomicMoveError);
                Files.move(tempFile, targetFile, StandardCopyOption.REPLACE_EXISTING);
            }
            Files.deleteIfExists(backupFile);
        } catch (Exception e) {
            AgenticBuddy.LOGGER.error("写入文件失败: {}", targetFile, e);
            if (hadOriginal && Files.exists(backupFile)) {
                try {
                    Files.move(backupFile, targetFile, StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception restoreError) {
                    AgenticBuddy.LOGGER.error("回滚备份失败: {}", targetFile, restoreError);
                }
            }
            throw e;
        } finally {
            Files.deleteIfExists(tempFile);
            if (!hadOriginal) {
                Files.deleteIfExists(backupFile);
            }
        }
    }

    private static List<String> parseBoundWorkspaceIds(List<String> lines) {
        LinkedHashSet<String> workspaceIds = new LinkedHashSet<>();
        boolean inBindings = false;
        boolean inWorkspaces = false;
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            boolean topLevel = !line.startsWith(" ") && !line.startsWith("\t");
            if (topLevel) {
                inBindings = "bindings:".equals(trimmed);
                inWorkspaces = false;
                if (trimmed.startsWith("workspace:")) {
                    addWorkspaceValue(workspaceIds, trimmed.substring("workspace:".length()));
                } else if (trimmed.startsWith("workspace_id:")) {
                    addWorkspaceValue(workspaceIds, trimmed.substring("workspace_id:".length()));
                }
                continue;
            }
            if (!inBindings) {
                continue;
            }
            if (trimmed.startsWith("workspaceId:")) {
                addWorkspaceValue(workspaceIds, trimmed.substring("workspaceId:".length()));
                continue;
            }
            if (trimmed.startsWith("workspaces:")) {
                String rest = trimmed.substring("workspaces:".length()).trim();
                inWorkspaces = true;
                if (rest.startsWith("[") && rest.endsWith("]")) {
                    String content = rest.substring(1, rest.length() - 1);
                    for (String part : content.split(",")) {
                        addWorkspaceValue(workspaceIds, part);
                    }
                }
                continue;
            }
            if (inWorkspaces) {
                if (trimmed.startsWith("- ")) {
                    addWorkspaceValue(workspaceIds, trimmed.substring(2));
                } else if (!trimmed.startsWith("#")) {
                    inWorkspaces = false;
                }
            }
        }
        List<String> result = new ArrayList<>(workspaceIds);
        if (result.size() <= MAX_BOUND_WORKSPACES) {
            return result;
        }
        return new ArrayList<>(result.subList(0, MAX_BOUND_WORKSPACES));
    }

    private static List<String> normalizeWorkspaceIds(List<String> workspaceIds) {
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        if (workspaceIds != null) {
            for (String workspaceId : workspaceIds) {
                String normalized = normalizeWorkspaceId(workspaceId);
                if (!normalized.isEmpty()) {
                    unique.add(normalized);
                }
                if (unique.size() >= MAX_BOUND_WORKSPACES) {
                    break;
                }
            }
        }
        return new ArrayList<>(unique);
    }

    private static void addWorkspaceValue(LinkedHashSet<String> workspaceIds, String rawValue) {
        String normalized = normalizeWorkspaceId(rawValue);
        if (normalized.isEmpty()) {
            return;
        }
        workspaceIds.add(normalized);
    }
}
