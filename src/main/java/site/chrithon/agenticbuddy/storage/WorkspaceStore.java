package site.chrithon.agenticbuddy.storage;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

public final class WorkspaceStore {
    private WorkspaceStore() {
    }

    public static Path registerWorkspace(ServerPlayer player, String workspaceId, int x1, int y1, int z1, int x2, int y2, int z2) {
        try {
            String id = sanitizeWorkspaceId(workspaceId);
            validateWorkspaceId(id);
            Path dir = getWorkspaceDir(player);
            Files.createDirectories(dir);
            Path file = dir.resolve(id + ".yaml");
            int minX = Math.min(x1, x2);
            int minY = Math.min(y1, y2);
            int minZ = Math.min(z1, z2);
            int maxX = Math.max(x1, x2);
            int maxY = Math.max(y1, y2);
            int maxZ = Math.max(z1, z2);
            Files.writeString(file, buildWorkspaceYaml(player, id, minX, minY, minZ, maxX, maxY, maxZ), StandardCharsets.UTF_8);
            return file;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("注册工作区失败: " + e.getMessage(), e);
        }
    }

    public static List<String> listWorkspaceIds(ServerPlayer player) {
        try {
            Path dir = getWorkspaceDir(player);
            if (!Files.isDirectory(dir)) {
                return List.of();
            }
            List<String> ids = new ArrayList<>();
            try (Stream<Path> stream = Files.list(dir)) {
                stream
                    .filter(path -> Files.isRegularFile(path) && path.getFileName().toString().endsWith(".yaml"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .forEach(path -> ids.add(stripYamlSuffix(path.getFileName().toString())));
            }
            return ids;
        } catch (Exception e) {
            return List.of();
        }
    }

    public static boolean workspaceExists(ServerPlayer player, String workspaceId) {
        String id = sanitizeWorkspaceId(workspaceId);
        if (id.isEmpty()) {
            return false;
        }
        return Files.exists(getWorkspaceDir(player).resolve(id + ".yaml"));
    }

    public static boolean removeWorkspace(ServerPlayer player, String workspaceId) {
        try {
            String id = sanitizeWorkspaceId(workspaceId);
            validateWorkspaceId(id);
            return Files.deleteIfExists(getWorkspaceDir(player).resolve(id + ".yaml"));
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean renameWorkspace(ServerPlayer player, String oldWorkspaceId, String newWorkspaceId) {
        try {
            String oldId = sanitizeWorkspaceId(oldWorkspaceId);
            String newId = sanitizeWorkspaceId(newWorkspaceId);
            validateWorkspaceId(oldId);
            validateWorkspaceId(newId);
            Path dir = getWorkspaceDir(player);
            Path oldFile = dir.resolve(oldId + ".yaml");
            Path newFile = dir.resolve(newId + ".yaml");
            if (!Files.exists(oldFile) || Files.exists(newFile)) {
                return false;
            }
            Files.move(oldFile, newFile, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static String sanitizeWorkspaceId(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().toLowerCase();
    }

    private static void validateWorkspaceId(String value) {
        if (!value.matches("^[a-z][a-z0-9_-]{0,31}$")) {
            throw new IllegalArgumentException("workspace_id 仅支持英文小写，需字母开头，可含数字、_、-，长度 1-32。");
        }
    }

    private static String buildWorkspaceYaml(ServerPlayer player, String workspaceId, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        StringBuilder builder = new StringBuilder();
        builder.append("id: \"").append(workspaceId).append("\"\n");
        builder.append("owner_uuid: \"").append(player.getUUID()).append("\"\n");
        builder.append("dimension: \"").append(player.level().dimension().location()).append("\"\n");
        builder.append("bounds:\n");
        builder.append("  min:\n");
        builder.append("    x: ").append(minX).append("\n");
        builder.append("    y: ").append(minY).append("\n");
        builder.append("    z: ").append(minZ).append("\n");
        builder.append("  max:\n");
        builder.append("    x: ").append(maxX).append("\n");
        builder.append("    y: ").append(maxY).append("\n");
        builder.append("    z: ").append(maxZ).append("\n");
        builder.append("created_at: \"").append(Instant.now()).append("\"\n");
        return builder.toString();
    }

    private static Path getWorkspaceDir(ServerPlayer player) {
        Path worldRoot = player.getServer().getWorldPath(LevelResource.ROOT);
        return worldRoot.resolve("agenticbuddy").resolve("workspaces").resolve(player.getUUID().toString());
    }

    private static String stripYamlSuffix(String value) {
        if (!value.endsWith(".yaml")) {
            return value;
        }
        return value.substring(0, value.length() - 5);
    }
}
