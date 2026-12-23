package dev.localllm.harness.infrastructure.out.agents.mapper;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ValueMapping;

import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.PermissionMode;

/**
 * Converts the values Claude Code uses in agent files.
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
}
