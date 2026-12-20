package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code knowledge.toggle}.
 *
 * @param enabled whether the session searches the knowledge base
 */
public record KnowledgeToggleParams(
    @Nullable Boolean enabled) {
}
