package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * Changes the sources or the switch of a collection.
 *
 * @param name collection name
 * @param workingDirectory directory of the session; relative sources are resolved against it
 * @param addSources folders and files to add
 * @param removeSources locations of the sources to remove, as listed
 * @param enabled new switch; {@code null} keeps it
 */
public record UpdateCollectionCommand(String name, Path workingDirectory, List<Path> addSources,
    List<String> removeSources, @Nullable Boolean enabled) {

  /**
   * Copies the source lists.
   */
  public UpdateCollectionCommand {
    addSources = List.copyOf(addSources);
    removeSources = List.copyOf(removeSources);
  }
}
