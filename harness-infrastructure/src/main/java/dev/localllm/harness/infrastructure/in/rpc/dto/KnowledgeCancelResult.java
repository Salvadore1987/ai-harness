package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code knowledge.cancel}.
 *
 * @param cancelled {@code false} if the collection was not being indexed
 */
public record KnowledgeCancelResult(
    boolean cancelled) {
}
