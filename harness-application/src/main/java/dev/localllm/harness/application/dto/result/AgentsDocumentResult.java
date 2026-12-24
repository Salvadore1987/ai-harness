package dev.localllm.harness.application.dto.result;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

/**
 * Document about the agents.
 *
 * @param markdown the document
 * @param file absolute path of the written file; {@code null} if no file was requested
 */
public record AgentsDocumentResult(String markdown, @Nullable Path file) {
}
