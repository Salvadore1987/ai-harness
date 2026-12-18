package dev.localllm.harness.application.dto.result;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

/**
 * An exported session.
 *
 * @param markdown the exported document
 * @param file absolute path of the written file; {@code null} if no file was requested
 */
public record ExportedSessionResult(String markdown, @Nullable Path file) {
}
