package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

import dev.localllm.harness.application.model.KnowledgeExportFormat;

/**
 * Exports a collection to a file.
 *
 * @param name collection name
 * @param workingDirectory directory of the session; a relative {@code path} is resolved against it
 * @param path file to write; blank or a directory gets the name of the collection with the
 *     extension of the format
 * @param format file format
 * @param vectors whether to export the vectors too
 */
public record ExportCollectionCommand(String name, Path workingDirectory, String path,
    KnowledgeExportFormat format, boolean vectors) {
}
