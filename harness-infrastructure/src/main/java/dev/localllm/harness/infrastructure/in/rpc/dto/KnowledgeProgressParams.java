package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Params of the {@code knowledge.progress} notification.
 *
 * @param collectionId collection id
 * @param collection name of the collection
 * @param done documents embedded so far
 * @param total documents to embed
 */
public record KnowledgeProgressParams(
    String collectionId,
    String collection,
    int done,
    int total) {
}
