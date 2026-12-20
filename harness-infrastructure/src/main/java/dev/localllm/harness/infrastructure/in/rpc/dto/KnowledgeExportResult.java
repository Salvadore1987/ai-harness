package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code knowledge.export}.
 *
 * @param collection name of the collection
 * @param file absolute path of the written file
 * @param chunks exported chunks
 * @param vectors whether the vectors were exported
 */
public record KnowledgeExportResult(
    String collection,
    String file,
    int chunks,
    boolean vectors) {
}
