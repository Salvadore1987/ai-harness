package dev.localllm.harness.application.dto.result;

import java.nio.file.Path;

/**
 * An exported collection.
 *
 * @param collection collection name
 * @param file absolute path of the written file
 * @param chunks exported chunks
 * @param vectors whether the vectors were exported
 */
public record ExportedCollectionResult(String collection, Path file, int chunks,
    boolean vectors) {
}
