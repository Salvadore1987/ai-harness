package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code knowledge.create}.
 *
 * @param name slug of the collection
 * @param scope {@code global} (default) or {@code project}
 * @param sources folders and files to index
 * @param cwd directory of a session, absolute; absent for the current one
 */
public record KnowledgeCreateParams(
    @Nullable String name,
    @Nullable String scope,
    @Nullable List<String> sources,
    @Nullable String cwd) {
}
