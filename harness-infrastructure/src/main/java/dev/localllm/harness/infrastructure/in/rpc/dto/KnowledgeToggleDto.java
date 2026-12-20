package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code knowledge.toggle}.
 *
 * @param enabled whether the session searches the knowledge base
 */
public record KnowledgeToggleDto(
    boolean enabled) {
}
