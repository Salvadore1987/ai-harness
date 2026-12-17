package dev.localllm.harness.infrastructure.in.rpc.mapper;

import java.util.Locale;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.infrastructure.in.rpc.dto.CompactionDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.LogParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.McpStatusParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcError;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnCompleteParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnErrorParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnTextParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnToolCallParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnToolResultParams;
import dev.localllm.harness.infrastructure.out.mcp.McpServerState;
import dev.localllm.harness.infrastructure.out.mcp.McpServerStatus;
import dev.localllm.harness.infrastructure.out.tools.EditDiff;

/**
 * Builds the params of the notifications the harness sends: the events of a turn, the MCP
 * states and the user-facing log. Enumerations go over the wire in lower case.
 */
@Mapper(imports = EditDiff.class)
public interface RpcNotificationMapper {

  /**
   * Params of {@code turn.thinking} or {@code turn.content}.
   *
   * @param turnId id of the turn
   * @param text streamed fragment
   * @return params
   */
  @Mapping(target = "turnId", source = "turnId")
  @Mapping(target = "text", source = "text")
  TurnTextParams toTurnText(String turnId, String text);

  /**
   * Params of {@code turn.toolCall}.
   *
   * @param turnId id of the turn
   * @param call requested call
   * @return params
   */
  @Mapping(target = "turnId", source = "turnId")
  @Mapping(target = "callId", source = "call.id")
  @Mapping(target = "name", source = "call.name")
  @Mapping(target = "arguments", source = "call.argumentsJson")
  TurnToolCallParams toTurnToolCall(String turnId, ToolCall call);

  /**
   * Params of {@code turn.toolResult}; the output of a successful {@code edit_file} is split into
   * its headline and the diff.
   *
   * @param turnId id of the turn
   * @param result outcome of the call
   * @return params
   */
  @Mapping(target = "turnId", source = "turnId")
  @Mapping(target = "callId", source = "result.callId")
  @Mapping(target = "name", source = "result.toolName")
  @Mapping(target = "ok", expression = "java(!result.error())")
  @Mapping(target = "output", expression =
      "java(EditDiff.isDiff(result) ? EditDiff.headline(result) : result.output())")
  @Mapping(target = "truncated", source = "result.truncated")
  @Mapping(target = "durationMs", expression = "java(result.duration().toMillis())")
  @Mapping(target = "diff", expression = "java(EditDiff.diff(result))")
  TurnToolResultParams toTurnToolResult(String turnId, ToolResult result);

  /**
   * Params of {@code turn.complete}.
   *
   * @param turnId id of the turn
   * @param result summary of the turn
   * @return params
   */
  @Mapping(target = "turnId", source = "turnId")
  @Mapping(target = "status", source = "result.status")
  @Mapping(target = "promptTokens", source = "result.promptTokens")
  @Mapping(target = "completionTokens", source = "result.completionTokens")
  @Mapping(target = "durationMs", expression = "java(result.elapsed().toMillis())")
  TurnCompleteParams toTurnComplete(String turnId, TurnResult result);

  /**
   * Params of {@code turn.error}.
   *
   * @param turnId id of the turn
   * @param error code and message, as in an error response
   * @return params
   */
  @Mapping(target = "turnId", source = "turnId")
  @Mapping(target = "code", source = "error.code")
  @Mapping(target = "message", source = "error.message")
  TurnErrorParams toTurnError(String turnId, RpcError error);

  /**
   * Params of {@code session.compacted}.
   *
   * @param result outcome of the automatic compaction
   * @return params
   */
  CompactionDto toCompaction(CompactionResult result);

  /**
   * Params of {@code mcp.status}.
   *
   * @param status state of a server
   * @return params
   */
  McpStatusParams toMcpStatus(McpServerStatus status);

  /**
   * Params of {@code log}.
   *
   * @param level {@code info} or {@code warn}
   * @param message text for the user
   * @return params
   */
  @Mapping(target = "level", source = "level")
  @Mapping(target = "message", source = "message")
  LogParams toLog(String level, String message);

  /**
   * Wire name of a turn status.
   *
   * @param status status
   * @return lower-case name
   */
  default String toWireName(TurnStatus status) {
    return status.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Wire name of an MCP server state.
   *
   * @param state state
   * @return lower-case name
   */
  default String toWireName(McpServerState state) {
    return state.name().toLowerCase(Locale.ROOT);
  }
}
