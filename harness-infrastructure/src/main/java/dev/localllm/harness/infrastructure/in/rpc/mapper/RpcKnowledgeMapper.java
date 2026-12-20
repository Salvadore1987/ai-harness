package dev.localllm.harness.infrastructure.in.rpc.mapper;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.command.AddSessionToKnowledgeCommand;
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
import dev.localllm.harness.application.dto.result.ExportedCollectionResult;
import dev.localllm.harness.application.dto.result.ImportedCollectionResult;
import dev.localllm.harness.application.dto.result.IndexingResult;
import dev.localllm.harness.application.dto.result.KnowledgeCollectionResult;
import dev.localllm.harness.application.dto.result.KnowledgeHitResult;
import dev.localllm.harness.application.dto.result.KnowledgeToggleResult;
import dev.localllm.harness.application.model.KnowledgeExportFormat;
import dev.localllm.harness.application.model.KnowledgeScope;
import dev.localllm.harness.application.model.KnowledgeSourceKind;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocol;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocolException;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeCollectionDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeCreateParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeExportParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeExportResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeHitDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeImportResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeIndexResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeSearchParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeSearchResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeToggleDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeUpdateParams;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Converts the knowledge base between the protocol records and the use cases.
 */
@Mapper
public interface RpcKnowledgeMapper {

  /**
   * Asks for the collections a directory sees, or for all of them.
   *
   * @param workingDirectory directory of a session; {@code null} for every collection
   * @return criteria
   */
  default ListCollectionsCriteria toListCriteria(@Nullable Path workingDirectory) {
    return new ListCollectionsCriteria(workingDirectory);
  }

  /**
   * Builds the command that creates a collection.
   *
   * @param name slug of the collection
   * @param workingDirectory directory of the session
   * @param request params with the scope and the sources
   * @return create command
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "scope", expression = "java(toScope(request.scope()))")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "sources", expression = "java(toPaths(request.sources()))")
  CreateCollectionCommand toCreateCommand(String name, Path workingDirectory,
      KnowledgeCreateParams request);

  /**
   * Builds the command that changes a collection.
   *
   * @param name id or name of the collection
   * @param workingDirectory directory of the session
   * @param request params with the changes
   * @return update command
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "addSources", expression = "java(toPaths(request.addSources()))")
  @Mapping(target = "removeSources", source = "request.removeSources",
      defaultExpression = "java(List.of())")
  @Mapping(target = "enabled", source = "request.enabled")
  UpdateCollectionCommand toUpdateCommand(String name, Path workingDirectory,
      KnowledgeUpdateParams request);

  /**
   * Builds the command that deletes a collection.
   *
   * @param name id or name of the collection
   * @param workingDirectory directory of the session
   * @return the command
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  DeleteCollectionCommand toDeleteCommand(String name, Path workingDirectory);

  /**
   * Builds the command that indexes a collection.
   *
   * @param name id or name of the collection
   * @param workingDirectory directory of the session
   * @return the command
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  IndexCollectionCommand toIndexCommand(String name, Path workingDirectory);

  /**
   * Builds the command that stops the indexing of a collection.
   *
   * @param name id or name of the collection
   * @param workingDirectory directory of the session
   * @return the command
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  CancelIndexingCommand toCancelCommand(String name, Path workingDirectory);

  /**
   * Builds the criteria of a search.
   *
   * @param query what to look for
   * @param workingDirectory directory of the session
   * @param request params with the collection and the limit
   * @return criteria
   */
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "query", source = "query")
  @Mapping(target = "collection", source = "request.collection")
  @Mapping(target = "limit", source = "request.limit")
  SearchKnowledgeCriteria toSearchCriteria(String query, Path workingDirectory,
      KnowledgeSearchParams request);

  /**
   * Builds the command that exports a collection.
   *
   * @param name id or name of the collection
   * @param workingDirectory directory of the session
   * @param request params with the file and the format
   * @return export command
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "path", source = "request.path", defaultValue = "")
  @Mapping(target = "format", expression = "java(toFormat(request.format()))")
  @Mapping(target = "vectors",
      expression = "java(!Boolean.FALSE.equals(request.vectors()))")
  ExportCollectionCommand toExportCommand(String name, Path workingDirectory,
      KnowledgeExportParams request);

  /**
   * Builds the command that imports a bundle.
   *
   * @param workingDirectory directory of the session
   * @param path bundle file
   * @return import command
   */
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "path", source = "path")
  ImportCollectionCommand toImportCommand(Path workingDirectory, String path);

  /**
   * Builds the command that switches the knowledge base of the session.
   *
   * @param state conversation with the session
   * @param enabled new value
   * @return toggle command
   */
  @Mapping(target = "sessionId", source = "state.sessionId")
  @Mapping(target = "enabled", source = "enabled")
  ToggleKnowledgeCommand toToggleCommand(SessionState state, boolean enabled);

  /**
   * Builds the command that saves a session to the knowledge base.
   *
   * @param sessionId the session
   * @return the command
   */
  default AddSessionToKnowledgeCommand toAddSessionCommand(SessionId sessionId) {
    return new AddSessionToKnowledgeCommand(sessionId);
  }

  /**
   * Converts the listed collections.
   *
   * @param collections collections
   * @return protocol record
   */
  default KnowledgeListResult toListResult(List<KnowledgeCollectionResult> collections) {
    return new KnowledgeListResult(collections.stream().map(this::toCollectionDto).toList());
  }

  /**
   * Converts the found fragments.
   *
   * @param hits fragments, closest first
   * @return protocol record
   */
  default KnowledgeSearchResult toSearchResult(List<KnowledgeHitResult> hits) {
    return new KnowledgeSearchResult(hits.stream().map(this::toHitDto).toList());
  }

  /**
   * Converts a collection.
   *
   * @param collection a collection
   * @return protocol record
   */
  KnowledgeCollectionDto toCollectionDto(KnowledgeCollectionResult collection);

  /**
   * Converts a found fragment.
   *
   * @param hit a found fragment
   * @return protocol record
   */
  KnowledgeHitDto toHitDto(KnowledgeHitResult hit);

  /**
   * Converts the outcome of an indexing.
   *
   * @param result the outcome of an indexing
   * @return protocol record
   */
  KnowledgeIndexResult toIndexResult(IndexingResult result);

  /**
   * Converts an exported collection.
   *
   * @param result an exported collection
   * @return protocol record
   */
  KnowledgeExportResult toExportResult(ExportedCollectionResult result);

  /**
   * Converts an imported collection.
   *
   * @param result an imported collection
   * @return protocol record
   */
  KnowledgeImportResult toImportResult(ImportedCollectionResult result);

  /**
   * Converts the switch of a session.
   *
   * @param result the switch of a session
   * @return protocol record
   */
  KnowledgeToggleDto toToggleDto(KnowledgeToggleResult result);

  /**
   * Path as text.
   *
   * @param path path
   * @return text
   */
  default String toText(Path path) {
    return path.toString();
  }

  /**
   * Wire name of a scope.
   *
   * @param scope scope
   * @return lower-case name
   */
  default String toWireName(KnowledgeScope scope) {
    return scope.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Wire name of a kind of source.
   *
   * @param kind kind
   * @return lower-case name
   */
  default String toWireName(KnowledgeSourceKind kind) {
    return kind.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Reads a scope; absent means global.
   *
   * @param name {@code global} or {@code project}
   * @return scope
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} for another name
   */
  default KnowledgeScope toScope(@Nullable String name) {
    return name == null || name.isBlank() ? KnowledgeScope.GLOBAL
        : read(KnowledgeScope.class, name, "scope");
  }

  /**
   * Reads an export format; absent means a bundle.
   *
   * @param name {@code bundle} or {@code jsonl}
   * @return format
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} for another name
   */
  default KnowledgeExportFormat toFormat(@Nullable String name) {
    return name == null || name.isBlank() ? KnowledgeExportFormat.BUNDLE
        : read(KnowledgeExportFormat.class, name, "format");
  }

  /**
   * Reads paths of sources.
   *
   * @param paths paths, {@code null} for none
   * @return paths
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} for a malformed path
   */
  default List<Path> toPaths(@Nullable List<String> paths) {
    try {
      return paths == null ? List.of() : paths.stream().map(Path::of).toList();
    } catch (InvalidPathException e) {
      throw new RpcProtocolException(
          RpcProtocol.INVALID_PARAMS, "Неверный путь: " + e.getInput(), null);
    }
  }

  private static <E extends Enum<E>> E read(Class<E> type, String name, String param) {
    try {
      return Enum.valueOf(type, name.strip().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new RpcProtocolException(
          RpcProtocol.INVALID_PARAMS, "Неизвестное значение " + param + ": " + name, null);
    }
  }
}
