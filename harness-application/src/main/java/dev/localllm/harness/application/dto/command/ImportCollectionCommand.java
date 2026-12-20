package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

/**
 * Creates a collection from an exported bundle.
 *
 * @param workingDirectory directory of the session; a relative {@code path} is resolved against
 *     it, and a project collection goes to its project
 * @param path bundle file
 */
public record ImportCollectionCommand(Path workingDirectory, String path) {
}
