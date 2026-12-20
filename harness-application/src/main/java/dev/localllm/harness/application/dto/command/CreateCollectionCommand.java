package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;
import java.util.List;

import dev.localllm.harness.application.model.KnowledgeScope;

/**
 * Creates a knowledge collection; it is indexed by a separate command.
 *
 * @param name slug of the collection
 * @param scope who sees it
 * @param workingDirectory directory of the session; relative sources are resolved against it and
 *     a project collection belongs to its project
 * @param sources folders and files to index
 */
public record CreateCollectionCommand(String name, KnowledgeScope scope, Path workingDirectory,
    List<Path> sources) {

  /**
   * Copies the sources.
   */
  public CreateCollectionCommand {
    sources = List.copyOf(sources);
  }
}
