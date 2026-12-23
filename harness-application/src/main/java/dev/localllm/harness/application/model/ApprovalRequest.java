package dev.localllm.harness.application.model;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

/**
 * Question to the user about one tool call.
 *
 * @param sessionId session of the turn
 * @param workingDirectory directory of the session
 * @param call the call that waits
 * @param reason why the harness asks
 * @param alwaysRule rule that "always allow" stores; {@code null} if that answer is not offered
 * @param agent agent that made the call, {@code null} for a call of the chat itself
 */
public record ApprovalRequest(
    SessionId sessionId,
    Path workingDirectory,
    ToolCall call,
    ApprovalReason reason,
    @Nullable PermissionRule alwaysRule,
    @Nullable SubAgentCall agent) {
}
