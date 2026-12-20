package dev.localllm.harness.application.dto.result;

/**
 * Progress of indexing a collection.
 *
 * @param collectionId collection id
 * @param collection collection name
 * @param done documents embedded so far
 * @param total documents to embed
 */
public record KnowledgeProgressResult(String collectionId, String collection, int done,
    int total) {
}
