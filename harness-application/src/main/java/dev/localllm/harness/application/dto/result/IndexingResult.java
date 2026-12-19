package dev.localllm.harness.application.dto.result;

/**
 * Outcome of indexing a collection.
 *
 * @param collection collection name
 * @param indexed new and changed documents embedded
 * @param removed documents that vanished from the sources
 * @param unchanged documents left as they were
 * @param chunks chunks embedded
 * @param cancelled whether the indexing stopped before the end
 */
public record IndexingResult(String collection, int indexed, int removed, int unchanged,
    int chunks, boolean cancelled) {
}
