package dev.localllm.harness.application.model;

import org.jspecify.annotations.Nullable;

/**
 * A piece of a document small enough to embed and to show the model.
 *
 * @param source path of the file relative to its source, or the session id
 * @param text the piece
 * @param startLine first line in the document, from 1
 * @param endLine last line in the document, inclusive
 * @param title heading of the Markdown section; {@code null} outside Markdown
 */
public record KnowledgeChunk(String source, String text, int startLine, int endLine,
    @Nullable String title) {
}
