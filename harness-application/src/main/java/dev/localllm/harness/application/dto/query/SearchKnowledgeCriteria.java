package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

/**
 * What to look for in the knowledge base.
 *
 * @param workingDirectory directory of the session, tells which collections it sees
 * @param query question or words, matched by meaning
 * @param collection name of the only collection to search; {@code null} for all of them
 * @param limit most fragments to return; {@code null} for the default
 */
public record SearchKnowledgeCriteria(Path workingDirectory, String query,
    @Nullable String collection, @Nullable Integer limit) {
}
