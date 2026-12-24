package dev.localllm.harness.infrastructure.in.rpc.mapper;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ValueMapping;

import dev.localllm.harness.application.dto.command.DeleteAgentCommand;
import dev.localllm.harness.application.dto.command.ExportAgentCommand;
import dev.localllm.harness.application.dto.command.SaveAgentCommand;
import dev.localllm.harness.application.dto.command.SetAgentParallelCommand;
import dev.localllm.harness.application.dto.command.ToggleAgentAutostartCommand;
import dev.localllm.harness.application.dto.query.DescribeAgentsCriteria;
import dev.localllm.harness.application.dto.query.GetAgentCriteria;
import dev.localllm.harness.application.dto.query.ListAgentsCriteria;
import dev.localllm.harness.application.dto.query.PreviewAgentImportCriteria;
import dev.localllm.harness.application.dto.query.ValidateAgentCriteria;
import dev.localllm.harness.application.dto.result.AgentAutostartResult;
import dev.localllm.harness.application.dto.result.AgentImportResult;
import dev.localllm.harness.application.dto.result.AgentResult;
import dev.localllm.harness.application.dto.result.AgentSummaryResult;
import dev.localllm.harness.application.dto.result.AgentsDocumentResult;
import dev.localllm.harness.application.dto.result.ExportedAgentResult;
import dev.localllm.harness.application.dto.result.SavedAgentResult;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentProblem;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocol;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocolException;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentAutostartDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentDefinitionDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentExportResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentImportPreviewResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentParallelDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentProblemDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentSavedResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentSummaryDto;
import dev.localllm.harness.infrastructure.in.shared.AgentProblemTexts;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Converts the params and results of {@code agent.*}. An agent travels in the shape of its file:
 * the permission mode and the memory have the values of Claude Code.
 */
@Mapper(imports = {List.class, Map.class})
public interface RpcAgentMapper {

  /**
   * Criteria of {@code agent.list}.
   *
   * @param workingDirectory project directory
   * @return criteria
   */
  default ListAgentsCriteria toListCriteria(Path workingDirectory) {
    return new ListAgentsCriteria(workingDirectory);
  }

  /**
   * Criteria of {@code agent.get}.
   *
   * @param name agent name
   * @param scope where the file lives, {@code null} for the agent the directory uses
   * @param workingDirectory project directory
   * @return criteria
   */
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  GetAgentCriteria toGetCriteria(
      String name, @Nullable WorkflowScope scope, Path workingDirectory);

  /**
   * Criteria of {@code agent.validate}.
   *
   * @param definition the agent
   * @param workingDirectory project directory
   * @return criteria
   */
  @Mapping(target = "definition", source = "definition")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  ValidateAgentCriteria toValidateCriteria(AgentDefinition definition, Path workingDirectory);

  /**
   * Command of {@code agent.save}.
   *
   * @param definition the agent
   * @param scope where the file lives
   * @param workingDirectory project directory
   * @param revision revision the editor opened
   * @return command
   */
  @Mapping(target = "definition", source = "definition")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  SaveAgentCommand toSaveCommand(AgentDefinition definition, WorkflowScope scope,
      Path workingDirectory, @Nullable String revision);

  /**
   * Command of {@code agent.delete}.
   *
   * @param name agent name
   * @param scope where the file lives
   * @param workingDirectory project directory
   * @return command
   */
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  DeleteAgentCommand toDeleteCommand(String name, WorkflowScope scope, Path workingDirectory);

  /**
   * Command of {@code agent.export}; the client has asked before it names an existing file.
   *
   * @param name agent name
   * @param scope where the agent lives, {@code null} for the one the directory uses
   * @param workingDirectory project directory, also the base of a relative path
   * @param modelInherit whether to write {@code model: inherit}
   * @param path file to write, {@code null} for none
   * @return command
   */
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "baseDirectory", source = "workingDirectory")
  @Mapping(target = "overwrite", constant = "true")
  ExportAgentCommand toExportCommand(String name, @Nullable WorkflowScope scope,
      Path workingDirectory, boolean modelInherit, @Nullable String path);

  /**
   * Criteria of {@code agent.doc}; the client has asked before it names an existing file.
   *
   * @param workingDirectory project directory, also the base of a relative path
   * @param path file to write, {@code null} for none
   * @return criteria
   */
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "baseDirectory", source = "workingDirectory")
  @Mapping(target = "path", source = "path")
  @Mapping(target = "overwrite", constant = "true")
  DescribeAgentsCriteria toDescribeCriteria(Path workingDirectory, @Nullable String path);

  /**
   * Criteria of {@code agent.import.preview}.
   *
   * @param workingDirectory project directory, also the base of a relative path
   * @param path the file
   * @return criteria
   */
  default PreviewAgentImportCriteria toImportCriteria(Path workingDirectory, String path) {
    return new PreviewAgentImportCriteria(
        workingDirectory.resolve(path).normalize(), workingDirectory);
  }

  /**
   * Command of {@code agent.parallel.set}.
   *
   * @param maxParallel the new limit
   * @return command
   */
  default SetAgentParallelCommand toSetParallelCommand(int maxParallel) {
    return new SetAgentParallelCommand(maxParallel);
  }

  /**
   * Command of {@code agent.autostart.toggle}.
   *
   * @param state conversation with the session
   * @param enabled new value
   * @return command
   */
  @Mapping(target = "sessionId", source = "state.sessionId")
  @Mapping(target = "enabled", source = "enabled")
  ToggleAgentAutostartCommand toToggleAutostartCommand(SessionState state, boolean enabled);

  /**
   * Reads an agent; missing fields read as empty, so that a draft can be checked.
   *
   * @param dto the agent of the client
   * @return the agent
   */
  @Mapping(target = "name", source = "name", defaultValue = "")
  @Mapping(target = "description", source = "description", defaultValue = "")
  @Mapping(target = "provider", source = "provider", defaultValue = "")
  @Mapping(target = "model", source = "model", defaultValue = "")
  @Mapping(target = "thinking", source = "thinking", defaultValue = "false")
  @Mapping(target = "skills", source = "skills", defaultExpression = "java(List.of())")
  @Mapping(target = "systemPrompt", source = "systemPrompt", defaultValue = "")
  @Mapping(target = "extra", source = "extra", defaultExpression = "java(Map.of())")
  AgentDefinition toDefinition(AgentDefinitionDto dto);

  /**
   * Builds an agent for the client.
   *
   * @param definition the agent
   * @return its shape on the wire
   */
  AgentDefinitionDto toDefinitionDto(AgentDefinition definition);

  /**
   * Result of {@code agent.list}.
   *
   * @param agents the agents
   * @return result
   */
  default AgentListResult toListResult(List<AgentSummaryResult> agents) {
    return new AgentListResult(toSummaryDtos(agents));
  }

  /**
   * Agents of {@code agent.list}.
   *
   * @param agents the agents
   * @return their summaries
   */
  List<AgentSummaryDto> toSummaryDtos(List<AgentSummaryResult> agents);

  /**
   * Result of {@code agent.get}.
   *
   * @param agent the agent
   * @return result
   */
  AgentDto toAgentDto(AgentResult agent);

  /**
   * Result of {@code agent.save}.
   *
   * @param saved the saved agent
   * @return result
   */
  AgentSavedResult toSavedResult(SavedAgentResult saved);

  /**
   * Result of {@code agent.export}.
   *
   * @param exported the exported agent
   * @return result
   */
  @Mapping(target = "path", source = "file")
  AgentExportResult toExportResult(ExportedAgentResult exported);

  /**
   * Result of {@code agent.doc}.
   *
   * @param document the document
   * @return result
   */
  @Mapping(target = "path", source = "file")
  AgentExportResult toExportResult(AgentsDocumentResult document);

  /**
   * Result of {@code agent.import.preview}.
   *
   * @param imported the agent of the file
   * @return result
   */
  AgentImportPreviewResult toImportPreviewResult(AgentImportResult imported);

  /**
   * Result of {@code agent.parallel.set}.
   *
   * @param maxParallel the limit in effect
   * @return result
   */
  default AgentParallelDto toParallelDto(int maxParallel) {
    return new AgentParallelDto(maxParallel);
  }

  /**
   * Result of {@code agent.autostart.toggle}.
   *
   * @param result switch after the change
   * @return result
   */
  AgentAutostartDto toAutostartDto(AgentAutostartResult result);

  /**
   * Problems of an agent.
   *
   * @param problems the problems
   * @return the problems with their descriptions
   */
  List<AgentProblemDto> toProblemDtos(List<AgentProblem> problems);

  /**
   * A problem of an agent with its description.
   *
   * @param problem the problem
   * @return the problem on the wire
   */
  default AgentProblemDto toProblemDto(AgentProblem problem) {
    return new AgentProblemDto(problem.kind().name().toLowerCase(Locale.ROOT), problem.detail(),
        AgentProblemTexts.describe(problem));
  }

  /**
   * Reads a scope.
   *
   * @param scope {@code global} or {@code project}
   * @return the scope
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} if it is absent or
   *     unknown
   */
  default WorkflowScope toScope(@Nullable String scope) {
    String value = RpcParams.required(scope, "scope");
    return switch (value) {
      case "global" -> WorkflowScope.GLOBAL;
      case "project" -> WorkflowScope.PROJECT;
      default -> throw unknown("scope", value);
    };
  }

  /**
   * Reads a scope the client may leave out.
   *
   * @param scope {@code global}, {@code project} or {@code null}
   * @return the scope, {@code null} for the agent the directory uses
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} if it is unknown
   */
  default @Nullable WorkflowScope toOptionalScope(@Nullable String scope) {
    return scope == null ? null : toScope(scope);
  }

  /**
   * Reads a permission mode.
   *
   * @param value value of the file
   * @return the mode, {@code null} if it is absent
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} if it is unknown
   */
  default @Nullable PermissionMode toPermissionMode(@Nullable String value) {
    return switch (value) {
      case null -> null;
      case "plan" -> PermissionMode.PLAN;
      case "default" -> PermissionMode.MANUAL;
      case "acceptEdits" -> PermissionMode.ACCEPT_EDITS;
      case "auto" -> PermissionMode.AUTO;
      default -> throw unknown("permissionMode", value);
    };
  }

  /**
   * Reads the scope of the memory of an agent.
   *
   * @param value value of the file
   * @return the scope, {@code null} if it is absent
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} if it is unknown
   */
  default @Nullable MemoryScope toMemoryScope(@Nullable String value) {
    return switch (value) {
      case null -> null;
      case "user" -> MemoryScope.GLOBAL;
      case "project" -> MemoryScope.PROJECT;
      default -> throw unknown("memory", value);
    };
  }

  /**
   * Writes a permission mode.
   *
   * @param mode the mode
   * @return value of the file
   */
  @ValueMapping(source = "PLAN", target = "plan")
  @ValueMapping(source = "MANUAL", target = "default")
  @ValueMapping(source = "ACCEPT_EDITS", target = "acceptEdits")
  @ValueMapping(source = "AUTO", target = "auto")
  @Nullable String toWireName(@Nullable PermissionMode mode);

  /**
   * Writes the scope of the memory of an agent.
   *
   * @param scope the scope
   * @return value of the file
   */
  @ValueMapping(source = "GLOBAL", target = "user")
  @ValueMapping(source = "PROJECT", target = "project")
  @Nullable String toWireName(@Nullable MemoryScope scope);

  /**
   * Wire name of a scope.
   *
   * @param scope scope
   * @return lower-case name
   */
  default String toWireName(WorkflowScope scope) {
    return scope.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Path as text.
   *
   * @param path path or {@code null}
   * @return text or {@code null}
   */
  default @Nullable String toText(@Nullable Path path) {
    return path == null ? null : path.toString();
  }

  private static RpcProtocolException unknown(String param, String value) {
    return new RpcProtocolException(
        RpcProtocol.INVALID_PARAMS, "Неизвестное значение " + param + ": " + value, null);
  }
}
