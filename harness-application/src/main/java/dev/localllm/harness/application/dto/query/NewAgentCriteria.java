package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

import dev.localllm.harness.application.model.ToolCall;

/**
 * Asks what an {@code agent_create} call is going to write.
 *
 * @param call the call
 * @param workingDirectory directory of the session
 */
public record NewAgentCriteria(ToolCall call, Path workingDirectory) {
}
