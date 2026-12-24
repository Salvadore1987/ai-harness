package dev.localllm.harness.infrastructure.in.rpc.mapper;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Locale;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.KnowledgeProgressResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.ApprovalReason;
import dev.localllm.harness.application.model.ApprovalRequest;
import dev.localllm.harness.application.model.MemoryChangeAction;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.PermissionRule;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.infrastructure.in.rpc.dto.ApprovalRequestedParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.CompactionDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeChangedParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeProgressParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.LogParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.McpStatusParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryChangedParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryEntryDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcError;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionModeChangedParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnAgentWaitingParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnCompleteParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnErrorParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnTextParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnToolCallParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnToolResultParams;
import dev.localllm.harness.infrastructure.in.shared.SessionMode;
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
   * @param agent the agent that did it, {@code null} for the chat
   * @return params
   */
  @Mapping(target = "turnId", source = "turnId")
  @Mapping(target = "text", source = "text")
  @Mapping(target = "subagentId", source = "agent.id")
  @Mapping(target = "parentSubagentId", source = "agent.parentId")
  @Mapping(target = "agent", source = "agent.agent")
  TurnTextParams toTurnText(String turnId, String text, @Nullable SubAgentCall agent);

  /**
   * Params of {@code turn.toolCall}.
   *
   * @param turnId id of the turn
   * @param call requested call
   * @param agent the agent that did it, {@code null} for the chat
   * @return params
   */
  @Mapping(target = "turnId", source = "turnId")
  @Mapping(target = "callId", source = "call.id")
  @Mapping(target = "name", source = "call.name")
  @Mapping(target = "arguments", source = "call.argumentsJson")
  @Mapping(target = "subagentId", source = "agent.id")
  @Mapping(target = "parentSubagentId", source = "agent.parentId")
  @Mapping(target = "agent", source = "agent.agent")
  TurnToolCallParams toTurnToolCall(
      String turnId, ToolCall call, @Nullable SubAgentCall agent);

  /**
   * Params of {@code turn.toolResult}; the output of a successful {@code edit_file} is split into
   * its headline and the diff.
   *
   * @param turnId id of the turn
   * @param result outcome of the call
   * @param agent the agent that did it, {@code null} for the chat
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
  @Mapping(target = "subagentId", source = "agent.id")
  @Mapping(target = "parentSubagentId", source = "agent.parentId")
  @Mapping(target = "agent", source = "agent.agent")
  TurnToolResultParams toTurnToolResult(
      String turnId, ToolResult result, @Nullable SubAgentCall agent);

  /**
   * Params of {@code turn.agentWaiting}.
   *
   * @param turnId id of the turn
   * @param agent the agent that waits
   * @param writer name of the agent that changes files, {@code null} when the wait is over
   * @return params
   */
  @Mapping(target = "turnId", source = "turnId")
  @Mapping(target = "subagentId", source = "agent.id")
  @Mapping(target = "agent", source = "agent.agent")
  @Mapping(target = "writer", source = "writer")
  TurnAgentWaitingParams toAgentWaiting(
      String turnId, SubAgentCall agent, @Nullable String writer);

  /**
   * Params of {@code approval.requested}.
   *
   * @param turnId id of the turn
   * @param approvalId id to answer with
   * @param request the question
   * @param diff change of the file, {@code null} for other tools
   * @return params
   */
  @Mapping(target = "turnId", source = "turnId")
  @Mapping(target = "approvalId", source = "approvalId")
  @Mapping(target = "name", source = "request.call.name")
  @Mapping(target = "arguments", source = "request.call.argumentsJson")
  @Mapping(target = "reason", source = "request.reason")
  @Mapping(target = "alwaysRule", source = "request.alwaysRule")
  @Mapping(target = "diff", source = "diff")
  @Mapping(target = "subagentId", source = "request.agent.id")
  @Mapping(target = "parentSubagentId", source = "request.agent.parentId")
  @Mapping(target = "agent", source = "request.agent.agent")
  ApprovalRequestedParams toApprovalRequested(
      String turnId, String approvalId, ApprovalRequest request, @Nullable String diff);

  /**
   * Params of {@code session.modeChanged}.
   *
   * @param mode new mode of the session
   * @return params
   */
  default SessionModeChangedParams toSessionModeChanged(SessionMode mode) {
    return new SessionModeChangedParams(mode.label());
  }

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
   * Wire name of the reason of a question.
   *
   * @param reason reason
   * @return lower-case name
   */
  default String toWireName(ApprovalReason reason) {
    return reason.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Text of a permission rule, as in the project settings.
   *
   * @param rule rule, {@code null} if there is none
   * @return for example {@code run_command(ls)}
   */
  default @Nullable String toWireName(@Nullable PermissionRule rule) {
    return rule == null ? null : rule.toString();
  }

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

  /**
   * Converts a change the model made to the memory into {@code memory.changed}.
   *
   * @param change the change
   * @return notification params
   */
  @Mapping(target = "action", expression = "java(toWireName(change.action()))")
  MemoryChangedParams toMemoryChanged(MemoryChangeResult change);

  /**
   * Params of {@code knowledge.progress}.
   *
   * @param progress progress of an indexing
   * @return params
   */
  KnowledgeProgressParams toKnowledgeProgress(KnowledgeProgressResult progress);

  /**
   * Params of {@code knowledge.changed}.
   *
   * @param collection collection name
   * @param action {@code saved}, {@code deleted} or {@code indexed}
   * @return params
   */
  @Mapping(target = "collection", source = "collection")
  @Mapping(target = "action", source = "action")
  KnowledgeChangedParams toKnowledgeChanged(String collection, String action);

  /**
   * Converts the entry of a memory change.
   *
   * @param entry entry
   * @return protocol record
   */
  MemoryEntryDto toMemoryEntryDto(MemoryEntryResult entry);

  /**
   * Writes a memory scope as {@code global} or {@code project}.
   *
   * @param scope scope
   * @return wire name
   */
  default String toWireName(MemoryScope scope) {
    return scope.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Path as text; the project of a global entry is {@code null}.
   *
   * @param path path or {@code null}
   * @return text or {@code null}
   */
  default @Nullable String toText(@Nullable Path path) {
    return path == null ? null : path.toString();
  }

  /**
   * Time as ISO-8601 text in UTC.
   *
   * @param instant time
   * @return text
   */
  default String toText(Instant instant) {
    return instant.toString();
  }

  /**
   * Writes a memory change as {@code saved} or {@code forgotten}.
   *
   * @param action the change
   * @return wire name
   */
  default String toWireName(MemoryChangeAction action) {
    return action.name().toLowerCase(Locale.ROOT);
  }
}
