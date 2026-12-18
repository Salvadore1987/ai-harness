package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

/**
 * Exports the long-term memory to Markdown.
 *
 * @param workingDirectory directory of the session: the global memory and that of its project
 *     are exported; {@code null} exports the whole memory
 * @param baseDirectory directory a relative {@code path} is resolved against
 * @param path file to write; {@code null} writes nothing, blank or a directory gets a generated
 *     {@code memory-<timestamp>.md} name
 */
public record ExportMemoryCommand(
    @Nullable Path workingDirectory, Path baseDirectory, @Nullable String path) {
}
