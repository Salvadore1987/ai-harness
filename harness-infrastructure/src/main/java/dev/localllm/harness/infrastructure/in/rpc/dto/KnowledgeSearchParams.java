package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code knowledge.search}.
 *
 * @param query question or words, matched by meaning
 * @param collection the only collection to search, by id or name; absent for every enabled one
 * @param limit most fragments to return, 5 by default, at most 20
 * @param cwd directory of a session, absolute; absent for the current one
 */
public record KnowledgeSearchParams(
    @Nullable String query,
    @Nullable String collection,
    @Nullable Integer limit,
    @Nullable String cwd) {
}
