package dev.localllm.harness.application.model;

/**
 * A chunk found by a search.
 *
 * @param collection collection the chunk belongs to
 * @param chunk the chunk
 * @param score cosine similarity to the query, higher is closer
 */
public record SearchHit(KnowledgeCollectionId collection, KnowledgeChunk chunk, double score) {
}
