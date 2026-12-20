package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code knowledge.update}; absent members stay as they are.
 *
 * @param collection id of the collection, or its name as the directory sees it
 * @param addSources folders and files to add
 * @param removeSources locations of the sources to remove, as listed
 * @param enabled whether searches use the collection
 * @param cwd directory of a session, absolute; absent for the current one
 */
public record KnowledgeUpdateParams(
    @Nullable String collection,
    @Nullable List<String> addSources,
    @Nullable List<String> removeSources,
    @Nullable Boolean enabled,
    @Nullable String cwd) {
}
