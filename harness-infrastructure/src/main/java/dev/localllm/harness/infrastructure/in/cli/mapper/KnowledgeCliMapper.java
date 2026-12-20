package dev.localllm.harness.infrastructure.in.cli.mapper;

import java.nio.file.Path;
import java.util.List;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.command.CancelIndexingCommand;
import dev.localllm.harness.application.dto.command.CreateCollectionCommand;
import dev.localllm.harness.application.dto.command.DeleteCollectionCommand;
import dev.localllm.harness.application.dto.command.ExportCollectionCommand;
import dev.localllm.harness.application.dto.command.ImportCollectionCommand;
import dev.localllm.harness.application.dto.command.IndexCollectionCommand;
import dev.localllm.harness.application.dto.command.ToggleKnowledgeCommand;
import dev.localllm.harness.application.dto.command.UpdateCollectionCommand;
import dev.localllm.harness.application.dto.query.ListCollectionsCriteria;
import dev.localllm.harness.application.dto.query.SearchKnowledgeCriteria;
import dev.localllm.harness.application.model.KnowledgeExportFormat;
import dev.localllm.harness.application.model.KnowledgeScope;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Builds the knowledge base commands and queries from the command line.
 */
@Mapper
public interface KnowledgeCliMapper {

  /**
   * Asks for the collections a directory sees. Written by hand: MapStruct takes a lone
   * {@link Path} for a collection.
   *
   * @param workingDirectory working directory
   * @return criteria
   */
  default ListCollectionsCriteria toListCriteria(Path workingDirectory) {
    return new ListCollectionsCriteria(workingDirectory);
  }

  /**
   * Builds the command that creates a collection.
   *
   * @param name collection name
   * @param scope who sees it
   * @param workingDirectory working directory
   * @param sources folders and files
   * @return create command
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "scope", source = "scope")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "sources", source = "sources")
  CreateCollectionCommand toCreateCommand(String name, KnowledgeScope scope,
      Path workingDirectory, List<Path> sources);

  /**
   * Builds the command that adds sources to a collection.
   *
   * @param name collection name
   * @param workingDirectory working directory
   * @param sources folders and files to add
   * @return update command
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "addSources", source = "sources")
  @Mapping(target = "removeSources", expression = "java(java.util.List.of())")
  @Mapping(target = "enabled", ignore = true)
  UpdateCollectionCommand toAddSourcesCommand(String name, Path workingDirectory,
      List<Path> sources);

  /**
   * Builds the command that deletes a collection.
   *
   * @param name collection name
   * @param workingDirectory working directory
   * @return delete command
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  DeleteCollectionCommand toDeleteCommand(String name, Path workingDirectory);

  /**
   * Builds the command that indexes a collection.
   *
   * @param name collection name
   * @param workingDirectory working directory
   * @return index command
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  IndexCollectionCommand toIndexCommand(String name, Path workingDirectory);

  /**
   * Builds the command that stops the indexing of a collection.
   *
   * @param name collection name
   * @param workingDirectory working directory
   * @return cancel command
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  CancelIndexingCommand toCancelCommand(String name, Path workingDirectory);

  /**
   * Builds a search of every enabled collection with the default limit.
   *
   * @param workingDirectory working directory
   * @param query what to look for
   * @return criteria
   */
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "query", source = "query")
  @Mapping(target = "collection", ignore = true)
  @Mapping(target = "limit", ignore = true)
  SearchKnowledgeCriteria toSearchCriteria(Path workingDirectory, String query);

  /**
   * Builds the command that exports a collection.
   *
   * @param name collection name
   * @param workingDirectory working directory
   * @param path file to write, empty for a generated name
   * @param format file format
   * @param vectors whether to export the vectors too
   * @return export command
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "path", source = "path")
  @Mapping(target = "format", source = "format")
  @Mapping(target = "vectors", source = "vectors")
  ExportCollectionCommand toExportCommand(String name, Path workingDirectory, String path,
      KnowledgeExportFormat format, boolean vectors);

  /**
   * Builds the command that imports a bundle.
   *
   * @param workingDirectory working directory
   * @param path bundle file
   * @return import command
   */
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "path", source = "path")
  ImportCollectionCommand toImportCommand(Path workingDirectory, String path);

  /**
   * Builds the command that switches the knowledge base of the session.
   *
   * @param session CLI state with the session
   * @param enabled new value
   * @return toggle command
   */
  @Mapping(target = "sessionId", source = "session.sessionId")
  @Mapping(target = "enabled", source = "enabled")
  ToggleKnowledgeCommand toToggleCommand(SessionState session, boolean enabled);
}
