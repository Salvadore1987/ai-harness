package dev.localllm.harness.application.dto.result;

import org.jspecify.annotations.Nullable;

/**
 * A fragment found in the knowledge base.
 *
 * @param collection name of its collection
 * @param source path of the file or id of the session it comes from
 * @param startLine first line in the source, from 1
 * @param endLine last line in the source, inclusive
 * @param title heading of the Markdown section; {@code null} outside Markdown
 * @param score cosine similarity to the query, higher is closer
 * @param text the fragment
 */
public record KnowledgeHitResult(String collection, String source, int startLine, int endLine,
    @Nullable String title, double score, String text) {
}
