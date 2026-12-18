package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

/**
 * Identifies the directory whose rules files are listed.
 *
 * @param workingDirectory directory of the session
 */
public record ListInstructionsCriteria(Path workingDirectory) {
}
