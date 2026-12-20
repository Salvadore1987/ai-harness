package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code knowledge.addSession}.
 *
 * @param sessionId session to add; absent for the current one
 */
public record KnowledgeAddSessionParams(
    @Nullable String sessionId) {
}
