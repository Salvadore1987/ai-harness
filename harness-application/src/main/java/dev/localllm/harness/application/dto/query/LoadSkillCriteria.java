package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

/**
 * Which skill to load.
 *
 * @param workingDirectory directory of the session
 * @param name skill name
 */
public record LoadSkillCriteria(Path workingDirectory, String name) {
}
