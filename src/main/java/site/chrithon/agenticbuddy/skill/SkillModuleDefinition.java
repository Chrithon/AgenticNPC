package site.chrithon.agenticbuddy.skill;

import java.util.List;
import java.util.Map;

public record SkillModuleDefinition(
        String id,
        String version,
        String title,
        List<String> prerequisites,
        List<String> tools,
        Map<String, Object> defaultConfig,
        boolean hasBuildPlan,
        String sourcePath
) {
}
