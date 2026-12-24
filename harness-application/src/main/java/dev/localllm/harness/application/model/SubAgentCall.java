package dev.localllm.harness.application.model;

import org.jspecify.annotations.Nullable;

/**
 * A call of {@code agent_run} whose agent is at work: tells whose output or question it is.
 *
 * @param id id of the call
 * @param parentId id of the call that started the calling agent, {@code null} if the chat or
 *     the agent of a workflow node called
 * @param agent name of the agent
 */
public record SubAgentCall(String id, @Nullable String parentId, String agent) {
}
