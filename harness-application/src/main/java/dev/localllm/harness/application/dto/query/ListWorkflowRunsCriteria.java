package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

/**
 * Whose runs to list.
 *
 * @param workingDirectory directory of the runs
 */
public record ListWorkflowRunsCriteria(Path workingDirectory) {
}
