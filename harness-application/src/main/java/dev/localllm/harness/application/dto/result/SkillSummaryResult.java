package dev.localllm.harness.application.dto.result;

import java.nio.file.Path;

import dev.localllm.harness.application.model.SkillSource;

/**
 * A skill as listed to the user.
 *
 * @param name skill name
 * @param description when to use it
 * @param source global or project
 * @param path folder of the skill
 */
public record SkillSummaryResult(String name, String description, SkillSource source, Path path) {
}
