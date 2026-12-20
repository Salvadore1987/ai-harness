package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * A knowledge collection.
 *
 * @param id collection id
 * @param name slug, unique in its scope
 * @param scope {@code global} or {@code project}
 * @param project project directory of a project collection; {@code null} for a global one
 * @param sources where its documents come from
 * @param embeddingModel model its vectors were made with
 * @param dimensions length of its vectors
 * @param enabled whether searches use it
 * @param documents indexed documents
 * @param sizeBytes bytes its index takes on disk
 * @param indexing whether it is being indexed now
 */
public record KnowledgeCollectionDto(
    String id,
    String name,
    String scope,
    @Nullable String project,
    List<KnowledgeSourceDto> sources,
    String embeddingModel,
    int dimensions,
    boolean enabled,
    int documents,
    long sizeBytes,
    boolean indexing) {
}
