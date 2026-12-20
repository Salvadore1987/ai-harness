package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code knowledge.list}.
 *
 * @param cwd directory of a session: the collections it sees; absent for every collection
 */
public record KnowledgeListParams(
    @Nullable String cwd) {
}
