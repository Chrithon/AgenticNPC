package site.chrithon.agenticbuddy.skill;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import site.chrithon.agenticbuddy.AgenticBuddy;

public final class SkillModuleRegistry {
    private static final Map<String, SkillModuleDefinition> DEFINITIONS = new ConcurrentHashMap<>();

    private SkillModuleRegistry() {
    }

    public static void clear() {
        DEFINITIONS.clear();
    }

    public static SkillModuleDefinition register(SkillModuleDefinition definition) {
        SkillModuleDefinition previous = DEFINITIONS.put(definition.id(), definition);
        if (previous == null) {
            AgenticBuddy.LOGGER.info("Registered skill module [{}] from {}", definition.id(), definition.sourcePath());
        } else {
            AgenticBuddy.LOGGER.info("Replaced skill module [{}] from {} with {}", definition.id(), previous.sourcePath(), definition.sourcePath());
        }
        return previous;
    }

    public static SkillModuleDefinition get(String id) {
        return DEFINITIONS.get(id);
    }

    public static Collection<SkillModuleDefinition> all() {
        return Collections.unmodifiableCollection(DEFINITIONS.values());
    }

    public static List<String> resolveEnabledSkills(Collection<String> requestedSkillIds) {
        return resolveEnabledSkillsDetailed(requestedSkillIds).enabledSkills();
    }

    public static SkillResolutionResult resolveEnabledSkillsDetailed(Collection<String> requestedSkillIds) {
        Set<String> requested = new LinkedHashSet<>(requestedSkillIds);
        Set<String> resolved = new LinkedHashSet<>();
        Map<String, List<String>> missingPrerequisites = new LinkedHashMap<>();
        boolean changed;
        do {
            changed = false;
            for (String skillId : requested) {
                if (resolved.contains(skillId)) {
                    continue;
                }
                SkillModuleDefinition definition = DEFINITIONS.get(skillId);
                if (definition == null) {
                    AgenticBuddy.LOGGER.warn("Skipping unknown skill [{}]", skillId);
                    continue;
                }
                if (resolved.containsAll(definition.prerequisites())) {
                    resolved.add(skillId);
                    missingPrerequisites.remove(skillId);
                    changed = true;
                } else {
                    List<String> missing = definition.prerequisites().stream()
                            .filter(prerequisite -> !resolved.contains(prerequisite))
                            .toList();
                    missingPrerequisites.put(skillId, missing);
                }
            }
        } while (changed);

        for (String skillId : requested) {
            if (resolved.contains(skillId)) {
                continue;
            }
            SkillModuleDefinition definition = DEFINITIONS.get(skillId);
            if (definition != null) {
                AgenticBuddy.LOGGER.warn("Skipping skill [{}] because prerequisites are missing: {}", skillId, missingPrerequisites.getOrDefault(skillId, definition.prerequisites()));
            }
        }
        return new SkillResolutionResult(List.copyOf(resolved), Map.copyOf(missingPrerequisites));
    }
}
