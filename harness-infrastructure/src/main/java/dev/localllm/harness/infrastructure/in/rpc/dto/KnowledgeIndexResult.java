package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code knowledge.index} and {@code knowledge.addSession}.
 *
 * @param collection name of the collection
 * @param indexed new and changed documents embedded
 * @param removed documents that vanished from the sources
 * @param unchanged documents left as they were
 * @param chunks chunks embedded
 * @param cancelled whether the indexing stopped before the end
 */
public record KnowledgeIndexResult(
    String collection,
    int indexed,
    int removed,
    int unchanged,
    int chunks,
    boolean cancelled) {
}
