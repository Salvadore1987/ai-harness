package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

/**
 * A skill the user calls with {@code /<name> [arguments]}.
 *
 * @param workingDirectory directory of the session
 * @param name skill name
 * @param arguments the rest of the user input, may be empty
 */
public record ExpandSkillCriteria(Path workingDirectory, String name, String arguments) {
}
