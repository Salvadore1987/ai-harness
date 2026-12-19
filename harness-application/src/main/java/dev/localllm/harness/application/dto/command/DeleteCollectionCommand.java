package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

/**
 * Deletes a knowledge collection with its index.
 *
 * @param name collection name
 * @param workingDirectory directory of the session, which tells the collections it sees
 */
public record DeleteCollectionCommand(String name, Path workingDirectory) {
}
