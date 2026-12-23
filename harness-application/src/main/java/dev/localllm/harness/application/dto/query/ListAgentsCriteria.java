package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

/**
 * Which agents to list.
 *
 * @param workingDirectory directory of the session
 */
public record ListAgentsCriteria(Path workingDirectory) {
}
