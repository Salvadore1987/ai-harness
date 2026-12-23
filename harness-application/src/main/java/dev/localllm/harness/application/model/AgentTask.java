package dev.localllm.harness.application.model;

/**
 * Arguments of an {@code agent_run} call.
 *
 * @param agent name of the agent
 * @param task what it has to do
 */
public record AgentTask(String agent, String task) {
}
