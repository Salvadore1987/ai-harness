package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Params of the {@code knowledge.changed} notification: lists of collections are out of
 * date.
 *
 * @param collection name of the collection
 * @param action {@code saved}, {@code deleted} or {@code indexed}
 */
public record KnowledgeChangedParams(
    String collection,
    String action) {
}
