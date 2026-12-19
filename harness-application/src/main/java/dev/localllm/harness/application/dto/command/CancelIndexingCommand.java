package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

/**
 * Stops the indexing of a collection after the current document.
 *
 * @param name collection name
 * @param workingDirectory directory of the session, which tells the collections it sees
 */
public record CancelIndexingCommand(String name, Path workingDirectory) {
}
