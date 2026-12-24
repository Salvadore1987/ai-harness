package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code agent.delete}.
 *
 * @param deleted whether there was something to delete
 */
public record AgentDeletedResult(
    boolean deleted) {
}
