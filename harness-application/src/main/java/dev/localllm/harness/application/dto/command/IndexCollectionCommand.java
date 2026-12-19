package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

/**
 * Indexes the new and changed documents of a collection and drops the vanished ones.
 *
 * @param name collection name
 * @param workingDirectory directory of the session, which tells the collections it sees
 */
public record IndexCollectionCommand(String name, Path workingDirectory) {
}
