package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

/**
 * Asks where the {@code INIT.md} rules file of a project is.
 *
 * @param workingDirectory directory of the session
 */
public record LocateProjectRulesCriteria(Path workingDirectory) {
}
