package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code knowledge.import}.
 *
 * @param collection name it got; differs from the exported one if that was taken
 * @param documents imported documents
 * @param chunks imported chunks
 * @param reembedded whether the vectors were made anew with the active embedding model
 */
public record KnowledgeImportResult(
    String collection,
    int documents,
    int chunks,
    boolean reembedded) {
}
