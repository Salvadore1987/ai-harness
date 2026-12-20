package dev.localllm.harness.application.model;

/**
 * A document of a knowledge source, known by its content hash before it is read.
 *
 * @param path path relative to its source, or the session id
 * @param sha256 hex SHA-256 of the content, to skip unchanged documents
 */
public record SourceDocument(String path, String sha256) {
}
