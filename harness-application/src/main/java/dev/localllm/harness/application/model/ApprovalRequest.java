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
 * @param agentFile file that {@code agent_create} is going to write, {@code null} for other tools
 */
public record ApprovalRequest(
    SessionId sessionId,
    Path workingDirectory,
    ToolCall call,
    ApprovalReason reason,
    @Nullable PermissionRule alwaysRule,
    @Nullable SubAgentCall agent,
    @Nullable AgentFile agentFile) {

  /**
   * Creates the question about a call that creates no agent.
   *
   * @param sessionId session of the turn
   * @param workingDirectory directory of the session
   * @param call the call that waits
   * @param reason why the harness asks
   * @param alwaysRule rule that "always allow" stores; {@code null} if that answer is not offered
   * @param agent agent that made the call, {@code null} for a call of the chat itself
   */
  public ApprovalRequest(SessionId sessionId, Path workingDirectory, ToolCall call,
      ApprovalReason reason, @Nullable PermissionRule alwaysRule, @Nullable SubAgentCall agent) {
    this(sessionId, workingDirectory, call, reason, alwaysRule, agent, null);
  }

  /**
   * Tells whether the user may answer {@link ApprovalDecision.Answer#ALLOW_EDITS}: the chat itself
   * changes a file of the project, and only the permission mode asks.
   *
   * @return whether the answer is offered
   */
  public boolean editsOffered() {
    // Only edits and commands too complex for a rule are asked about by the mode without a rule.
    return reason == ApprovalReason.MODE && agent == null && alwaysRule == null
        && !PermissionRule.COMMAND_TOOL.equals(call.name());
  }
}
