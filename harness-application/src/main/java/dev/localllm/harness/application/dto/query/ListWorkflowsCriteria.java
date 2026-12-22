package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

/**
 * Which workflows to list.
 *
 * @param workingDirectory directory of the session
 */
public record ListWorkflowsCriteria(Path workingDirectory) {
}
