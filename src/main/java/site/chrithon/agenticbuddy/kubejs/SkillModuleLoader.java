package site.chrithon.agenticbuddy.kubejs;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import dev.latvian.mods.kubejs.KubeJS;
import dev.latvian.mods.kubejs.script.ScriptManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;
import site.chrithon.agenticbuddy.AgenticBuddy;
import site.chrithon.agenticbuddy.entity.BuddyEntity;
import site.chrithon.agenticbuddy.storage.NpcProfileStore;

public final class SkillModuleLoader {
    private static final Set<Path> LOADED_DIRECTORIES = ConcurrentHashMap.newKeySet();

    private SkillModuleLoader() {
    }

    public static void reloadAll(MinecraftServer server) {
        LOADED_DIRECTORIES.clear();
        Path baseDir = server.getWorldPath(LevelResource.ROOT).resolve("agenticbuddy");
        if (!Files.isDirectory(baseDir)) {
            return;
        }
        try (Stream<Path> stream = Files.list(baseDir).filter(Files::isDirectory).sorted(Comparator.comparing(Path::toString))) {
            stream.forEach(SkillModuleLoader::loadNpcSkillModules);
        } catch (Exception e) {
            AgenticBuddy.LOGGER.error("Failed to load skill modules from {}", baseDir, e);
        }
    }

    public static void loadNpcSkillModules(ServerLevel level, BuddyEntity buddy) {
        loadNpcSkillModules(NpcProfileStore.getNpcDirectory(level, buddy));
    }

    public static void loadNpcSkillModules(Path npcDirectory) {
        ScriptManager manager = KubeJS.getStartupScriptManager();
        if (manager == null || npcDirectory == null || !Files.isDirectory(npcDirectory)) {
            return;
        }
        Path normalized = npcDirectory.toAbsolutePath().normalize();
        if (!LOADED_DIRECTORIES.add(normalized)) {
            return;
        }
        try {
            AgenticBuddyKubeJsBridge.pushSourcePath(normalized.resolve("skills"));
            manager.loadPackFromDirectory(normalized, "agenticbuddy", false);
            AgenticBuddy.LOGGER.info("Loaded skill modules from {}", normalized);
        } catch (Exception e) {
            LOADED_DIRECTORIES.remove(normalized);
            AgenticBuddy.LOGGER.error("Failed to load skill modules from {}", normalized, e);
        } finally {
            AgenticBuddyKubeJsBridge.clearSourcePath();
        }
    }
}
