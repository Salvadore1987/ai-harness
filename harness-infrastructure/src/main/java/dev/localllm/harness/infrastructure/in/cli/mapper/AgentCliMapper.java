package dev.localllm.harness.infrastructure.in.cli.mapper;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.Named;
import org.mapstruct.ValueMapping;

import dev.localllm.harness.application.dto.command.DeleteAgentCommand;
import dev.localllm.harness.application.dto.command.ExportAgentCommand;
import dev.localllm.harness.application.dto.command.SaveAgentCommand;
import dev.localllm.harness.application.dto.query.DescribeAgentsCriteria;
import dev.localllm.harness.application.dto.query.GetAgentCriteria;
import dev.localllm.harness.application.dto.query.ListAgentsCriteria;
import dev.localllm.harness.application.dto.query.PreviewAgentImportCriteria;
import dev.localllm.harness.application.dto.query.ValidateAgentCriteria;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.infrastructure.in.cli.AgentOptions;

/**
 * Builds the agent commands and queries from the command line.
 */
@Mapper(imports = {List.class, Map.class})
public interface AgentCliMapper {

  /**
   * Asks for the agents a directory sees. Written by hand: MapStruct takes a lone {@link Path}
   * for a collection.
   *
   * @param workingDirectory working directory
   * @return criteria
   */
  default ListAgentsCriteria toListCriteria(Path workingDirectory) {
    return new ListAgentsCriteria(workingDirectory);
  }

  /**
   * Asks for an agent file.
   *
   * @param name agent name
   * @param scope where the file lives, {@code null} for the agent the directory uses
   * @param workingDirectory working directory
   * @return criteria
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "scope", source = "scope")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  GetAgentCriteria toGetCriteria(String name, @Nullable WorkflowScope scope,
      Path workingDirectory);

  /**
   * Builds the command that writes an agent.
   *
   * @param definition the agent
   * @param scope where the file lives
   * @param workingDirectory working directory
   * @param revision revision the change is based on, {@code null} for a new file
   * @return save command
   */
  @Mapping(target = "definition", source = "definition")
  @Mapping(target = "scope", source = "scope")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "revision", source = "revision")
  SaveAgentCommand toSaveCommand(AgentDefinition definition, WorkflowScope scope,
      Path workingDirectory, @Nullable String revision);

  /**
   * Builds the command that exports an agent.
   *
   * @param name agent name
   * @param scope where the agent lives, {@code null} for the one the directory uses
   * @param workingDirectory working directory
   * @param modelInherit whether to write {@code model: inherit}
   * @param baseDirectory directory a relative path starts from
   * @param path file to write
   * @param overwrite whether an existing file is replaced
   * @return export command
   */
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "baseDirectory", source = "baseDirectory")
  ExportAgentCommand toExportCommand(String name, @Nullable WorkflowScope scope,
      Path workingDirectory, boolean modelInherit, Path baseDirectory, String path,
      boolean overwrite);

  /**
   * Asks for the document about the agents.
   *
   * @param workingDirectory working directory
   * @param baseDirectory directory a relative path starts from
   * @param path file to write
   * @param overwrite whether an existing file is replaced
   * @return criteria
   */
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "baseDirectory", source = "baseDirectory")
  DescribeAgentsCriteria toDescribeCriteria(Path workingDirectory, Path baseDirectory,
      String path, boolean overwrite);

  /**
   * Asks for the agent of a file.
   *
   * @param file the file
   * @param workingDirectory working directory
   * @return criteria
   */
  @Mapping(target = "file", source = "file")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  PreviewAgentImportCriteria toImportCriteria(Path file, Path workingDirectory);

  /**
   * Asks for the mistakes of an agent.
   *
   * @param definition the agent
   * @param workingDirectory working directory
   * @return criteria
   */
  @Mapping(target = "definition", source = "definition")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  ValidateAgentCriteria toValidateCriteria(AgentDefinition definition, Path workingDirectory);

  /**
   * Builds the command that deletes an agent.
   *
   * @param name agent name
   * @param scope where the file lives
   * @param workingDirectory working directory
   * @return delete command
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "scope", source = "scope")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  DeleteAgentCommand toDeleteCommand(String name, WorkflowScope scope, Path workingDirectory);

  /**
   * Builds an agent that has only a name.
   *
   * @param name agent name
   * @return the agent
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "description", constant = "")
  @Mapping(target = "provider", constant = "")
  @Mapping(target = "model", constant = "")
  @Mapping(target = "thinking", constant = "false")
  @Mapping(target = "skills", expression = "java(List.of())")
  @Mapping(target = "systemPrompt", constant = "")
  @Mapping(target = "permissionMode", ignore = true)
  @Mapping(target = "memory", ignore = true)
  @Mapping(target = "extra", expression = "java(Map.of())")
  AgentDefinition toEmptyDefinition(String name);

  /**
   * Changes the fields given in the options and keeps the others.
   *
   * @param agent the agent as it is
   * @param options changes of the command line
   * @param role new role, {@code null} to keep it
   * @return the changed agent
   */
  @Mapping(target = "name", source = "agent.name")
  @Mapping(target = "description", source = "options.description",
      defaultExpression = "java(agent.description())")
  @Mapping(target = "provider", source = "options.provider",
      defaultExpression = "java(agent.provider())")
  @Mapping(target = "model", source = "options.model",
      defaultExpression = "java(agent.model())")
  @Mapping(target = "thinking", source = "options.thinking",
      defaultExpression = "java(agent.thinking())")
  @Mapping(target = "skills", source = "options.skills",
      defaultExpression = "java(agent.skills())")
  @Mapping(target = "systemPrompt", source = "role",
      defaultExpression = "java(agent.systemPrompt())")
  @Mapping(target = "permissionMode", expression = "java(options.getPermissionMode() == null "
      + "? agent.permissionMode() : toPermissionMode(options.getPermissionMode()))")
  @Mapping(target = "memory", expression = "java(options.getMemory() == null "
      + "? agent.memory() : toMemoryScope(options.getMemory()))")
  @Mapping(target = "extra", expression = "java(keptExtra(agent, options))")
  AgentDefinition toChangedDefinition(AgentDefinition agent, AgentOptions options,
      @Nullable String role);

  /**
   * Reads a permission mode; {@code inherit} is no mode of its own.
   *
   * @param value value of the option
   * @return the mode, {@code null} for the mode of the caller
   */
  @ValueMapping(source = "plan", target = "PLAN")
  @ValueMapping(source = "default", target = "MANUAL")
  @ValueMapping(source = "acceptEdits", target = "ACCEPT_EDITS")
  @ValueMapping(source = "auto", target = "AUTO")
  @ValueMapping(source = "inherit", target = MappingConstants.NULL)
  @ValueMapping(source = MappingConstants.ANY_UNMAPPED, target = MappingConstants.THROW_EXCEPTION)
  @Nullable PermissionMode toPermissionMode(String value);

  /**
   * Reads a memory scope; {@code none} is no memory.
   *
   * @param value value of the option
   * @return the scope, {@code null} for none
   */
  @ValueMapping(source = "user", target = "GLOBAL")
  @ValueMapping(source = "project", target = "PROJECT")
  @ValueMapping(source = "none", target = MappingConstants.NULL)
  @ValueMapping(source = MappingConstants.ANY_UNMAPPED, target = MappingConstants.THROW_EXCEPTION)
  @Nullable MemoryScope toMemoryScope(String value);

  /**
   * Keeps the extra fields but an invalid value the options replace or remove.
   *
   * @param agent the agent as it is
   * @param options changes of the command line
   * @return extra fields of the changed agent
   */
  @Named("keptExtra")
  default Map<String, @Nullable Object> keptExtra(AgentDefinition agent, AgentOptions options) {
    Map<String, @Nullable Object> extra = new LinkedHashMap<>(agent.extra());
    if (options.getPermissionMode() != null) {
      extra.remove("permissionMode");
    }
    if (options.getMemory() != null) {
      extra.remove("memory");
    }
    return extra;
  }
}
