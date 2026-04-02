package site.chrithon.agenticbuddy.skill;

import java.util.List;
import java.util.Map;

public record SkillResolutionResult(
        List<String> enabledSkills,
        Map<String, List<String>> missingPrerequisites
) {
}
