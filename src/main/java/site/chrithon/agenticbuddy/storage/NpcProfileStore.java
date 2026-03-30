package site.chrithon.agenticbuddy.storage;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;
import site.chrithon.agenticbuddy.entity.BuddyEntity;

public class NpcProfileStore {
    private static final String NPC_TEMPLATE_PATH = "/templates/npc.yaml";
    private static final String MEMORY_TEMPLATE_PATH = "/templates/memory.md";
    private static final String SKILLS_TEMPLATE_PATH = "/templates/skills.yaml";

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
                      - followOwner
                      - disableFollow
                      - enableSneak
                      - disableSneak
                      - stayIdle
                      - defendOwner
                      - preferMelee
                      - preferRanged
                      - enableShield
                      - disableShield
                    """));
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

    private static void writeIfAbsent(Path file, String content) throws Exception {
        if (!Files.exists(file)) {
            Files.writeString(file, content, StandardCharsets.UTF_8);
        }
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
}
