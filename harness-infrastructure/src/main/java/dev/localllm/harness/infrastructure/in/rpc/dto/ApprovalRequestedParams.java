package dev.localllm.harness.infrastructure.in.rpc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * Params of {@code approval.requested}: a tool call waits for the consent of the user. The
 * question is closed by {@code approval.respond} or by the end of the turn.
 *
 * @param turnId id of the turn
 * @param approvalId id to answer with
 * @param name tool name
 * @param arguments arguments as the model sent them, JSON text
 * @param reason {@code mode}, {@code outside_project}, {@code permission_settings},
 *     {@code dangerous_command}, {@code agent_run}, {@code agent_create} or {@code plan}
 * @param alwaysRule rule that {@code always_allow} adds to the project settings, absent if that
 *     answer is not offered
 * @param diff unified diff of the change of a file, absent for other tools; that of a new agent
 *     starts with a line {@code +++ <path>}
 * @param subagentId id of the {@code agent_run} call whose agent asks, absent for the chat
 * @param parentSubagentId id of the call that started the calling agent, absent for the first
 *     level
 * @param agent name of the agent, absent with {@code subagentId}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApprovalRequestedParams(
    String turnId,
    String approvalId,
    String name,
    String arguments,
    String reason,
    @Nullable String alwaysRule,
    @Nullable String diff,
    @Nullable String subagentId,
    @Nullable String parentSubagentId,
    @Nullable String agent) {
}
