package dev.localllm.harness.application.dto.result;

import java.nio.file.Path;
import java.util.List;

import dev.localllm.harness.application.model.SkillSource;

/**
 * A loaded skill.
 *
 * @param name skill name
 * @param source global or project
 * @param path folder of the skill
 * @param body instructions of {@code SKILL.md}
 * @param files other files of the folder, relative to it
 */
public record SkillContentResult(String name, SkillSource source, Path path, String body,
    List<String> files) {
}
