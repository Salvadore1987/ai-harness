package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code knowledge.delete}, {@code knowledge.index} and {@code knowledge.cancel}.
 *
 * @param collection id of the collection, or its name as the directory sees it
 * @param cwd directory of a session, absolute; absent for the current one
 */
public record KnowledgeReferenceParams(
    @Nullable String collection,
    @Nullable String cwd) {
}
