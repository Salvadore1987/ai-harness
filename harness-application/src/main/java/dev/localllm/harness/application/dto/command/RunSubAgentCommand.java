package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

import dev.localllm.harness.application.model.AgentSeat;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;

/**
 * Runs the agent of an {@code agent_run} call.
 *
 * @param sessionId session of the turn that made the call
 * @param workingDirectory directory of that session
 * @param permissionMode mode of that turn at the moment of the call
 * @param call the call
 * @param seat seat of the agent among those that work at a time
 */
public record RunSubAgentCommand(
    SessionId sessionId,
    Path workingDirectory,
    PermissionMode permissionMode,
    ToolCall call,
    AgentSeat seat) {
}
