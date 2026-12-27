package dev.localllm.harness.infrastructure.out.agents.mapper;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.Named;
import org.mapstruct.ValueMapping;

import dev.localllm.harness.application.dto.command.CreateAgentCommand;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.infrastructure.out.agents.dto.NewAgentArguments;

/**
 * Converts the values Claude Code uses in agent files and the agents a model describes with them.
 */
@Mapper
public interface AgentFileMapper {

  /**
   * Reads a {@code permissionMode}.
   *
   * @param value value of the file
   * @return the mode, {@code null} if the harness does not know the value
   */
  @ValueMapping(source = "plan", target = "PLAN")
  @ValueMapping(source = "default", target = "MANUAL")
  @ValueMapping(source = "acceptEdits", target = "ACCEPT_EDITS")
  @ValueMapping(source = "auto", target = "AUTO")
  @ValueMapping(source = MappingConstants.ANY_UNMAPPED, target = MappingConstants.NULL)
  @Nullable PermissionMode toPermissionMode(@Nullable String value);

  /**
   * Writes a {@code permissionMode}.
   *
   * @param mode the mode
   * @return value of the file
   */
  @ValueMapping(source = "PLAN", target = "plan")
  @ValueMapping(source = "MANUAL", target = "default")
  @ValueMapping(source = "ACCEPT_EDITS", target = "acceptEdits")
  @ValueMapping(source = "AUTO", target = "auto")
  @Nullable String fromPermissionMode(@Nullable PermissionMode mode);

  /**
   * Reads a {@code memory}.
   *
   * @param value value of the file
   * @return the scope, {@code null} if the harness does not know the value
   */
  @ValueMapping(source = "user", target = "GLOBAL")
  @ValueMapping(source = "project", target = "PROJECT")
  @ValueMapping(source = MappingConstants.ANY_UNMAPPED, target = MappingConstants.NULL)
  @Nullable MemoryScope toMemoryScope(@Nullable String value);

  /**
   * Writes a {@code memory}.
   *
   * @param scope the scope
   * @return value of the file
   */
  @ValueMapping(source = "GLOBAL", target = "user")
  @ValueMapping(source = "PROJECT", target = "project")
  @Nullable String fromMemoryScope(@Nullable MemoryScope scope);

  /**
   * Builds the command of {@code agent_create}.
   *
   * @param scope {@code project}, {@code global} or {@code null} for the one in the definition
   * @param definition the agent as the model described it
   * @param workingDirectory working directory of the call
   * @return create command
   * @throws IllegalArgumentException for another scope
   */
  default CreateAgentCommand toCreateCommand(@Nullable String scope, NewAgentArguments definition,
      Path workingDirectory) {
    String given = scope == null || scope.isBlank() ? definition.scope() : scope;
    return new CreateAgentCommand(toDefinition(definition), toScope(given), workingDirectory);
  }

  /**
   * Builds the agent a model described.
   *
   * @param arguments the agent, maybe with mistakes
   * @return the agent; a value the harness does not know is among its extra fields
   */
  @Mapping(target = "name", source = "name", defaultValue = "")
  @Mapping(target = "description", source = "description", defaultValue = "")
  @Mapping(target = "provider", source = "provider", defaultValue = "")
  @Mapping(target = "model", source = "model", defaultValue = "")
  @Mapping(target = "thinking", source = "thinking", defaultValue = "false")
  @Mapping(target = "skills", source = "skills", qualifiedByName = "skillNames")
  @Mapping(target = "systemPrompt", source = "systemPrompt", defaultValue = "")
  @Mapping(target = "extra", source = "arguments", qualifiedByName = "unknownValues")
  AgentDefinition toDefinition(NewAgentArguments arguments);

  /**
   * Drops the empty values a model may put into the list.
   *
   * @param skills names, {@code null} if left out
   * @return the names
   */
  @Named("skillNames")
  default List<String> toSkillNames(@Nullable List<@Nullable String> skills) {
    return skills == null ? List.of() : skills.stream().filter(Objects::nonNull).toList();
  }

  /**
   * Collects the values the harness does not know, as reading a file does.
   *
   * @param arguments the agent
   * @return the values by field
   */
  @Named("unknownValues")
  default Map<String, @Nullable Object> unknownValues(NewAgentArguments arguments) {
    Map<String, @Nullable Object> unknown = new LinkedHashMap<>();
    String mode = arguments.permissionMode();
    if (mode != null && !mode.isBlank() && toPermissionMode(mode) == null) {
      unknown.put("permissionMode", mode);
    }
    String memory = arguments.memory();
    if (memory != null && !memory.isBlank() && toMemoryScope(memory) == null) {
      unknown.put("memory", memory);
    }
    return unknown;
  }

  /**
   * Reads the scope argument; absent means the project.
   *
   * @param scope {@code project}, {@code global} or {@code null}
   * @return scope
   * @throws IllegalArgumentException for any other value
   */
  default WorkflowScope toScope(@Nullable String scope) {
    return scope == null || scope.isBlank() ? WorkflowScope.PROJECT
        : WorkflowScope.valueOf(scope.strip().toUpperCase(Locale.ROOT));
  }
}
