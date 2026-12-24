package dev.localllm.harness.infrastructure.in.rpc.mapper;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.NullValueCheckStrategy;
import org.mapstruct.ValueMapping;

import dev.localllm.harness.application.dto.command.AddMemoryCommand;
import dev.localllm.harness.application.dto.command.CancelTurnCommand;
import dev.localllm.harness.application.dto.command.CompactSessionCommand;
import dev.localllm.harness.application.dto.command.DeleteMemoryCommand;
import dev.localllm.harness.application.dto.command.DeleteSessionCommand;
import dev.localllm.harness.application.dto.command.ExportMemoryCommand;
import dev.localllm.harness.application.dto.command.ExportSessionCommand;
import dev.localllm.harness.application.dto.command.InitProjectCommand;
import dev.localllm.harness.application.dto.command.PurgeSessionsCommand;
import dev.localllm.harness.application.dto.command.ResumeSessionCommand;
import dev.localllm.harness.application.dto.command.RunAgentTurnCommand;
import dev.localllm.harness.application.dto.command.SaveAnswerCommand;
import dev.localllm.harness.application.dto.command.SendMessageCommand;
import dev.localllm.harness.application.dto.command.StartSessionCommand;
import dev.localllm.harness.application.dto.command.StopModelCommand;
import dev.localllm.harness.application.dto.command.SwitchModelCommand;
import dev.localllm.harness.application.dto.command.SwitchProviderCommand;
import dev.localllm.harness.application.dto.command.ToggleMemoryCommand;
import dev.localllm.harness.application.dto.command.ToggleThinkingCommand;
import dev.localllm.harness.application.dto.command.UpdateMemoryCommand;
import dev.localllm.harness.application.dto.query.ContextUsageCriteria;
import dev.localllm.harness.application.dto.query.ExpandSkillCriteria;
import dev.localllm.harness.application.dto.query.ListMemoryCriteria;
import dev.localllm.harness.application.dto.query.ListModelsCriteria;
import dev.localllm.harness.application.dto.query.ListProvidersCriteria;
import dev.localllm.harness.application.dto.query.ListRunningModelsCriteria;
import dev.localllm.harness.application.dto.query.ListSessionsCriteria;
import dev.localllm.harness.application.dto.query.ListSkillsCriteria;
import dev.localllm.harness.application.dto.query.ListToolsCriteria;
import dev.localllm.harness.application.dto.query.LocateProjectRulesCriteria;
import dev.localllm.harness.application.dto.query.SessionHistoryCriteria;
import dev.localllm.harness.application.dto.query.SubAgentHistoryCriteria;
import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.ContextUsageResult;
import dev.localllm.harness.application.dto.result.ExportedMemoryResult;
import dev.localllm.harness.application.dto.result.ExportedSessionResult;
import dev.localllm.harness.application.dto.result.HistoryMessageResult;
import dev.localllm.harness.application.dto.result.InitProjectResult;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;
import dev.localllm.harness.application.dto.result.MemoryToggleResult;
import dev.localllm.harness.application.dto.result.ModelSummaryResult;
import dev.localllm.harness.application.dto.result.ProviderResult;
import dev.localllm.harness.application.dto.result.ProviderSummaryResult;
import dev.localllm.harness.application.dto.result.PurgedSessionsResult;
import dev.localllm.harness.application.dto.result.RunningModelResult;
import dev.localllm.harness.application.dto.result.SavedAnswerResult;
import dev.localllm.harness.application.dto.result.SessionSummaryResult;
import dev.localllm.harness.application.dto.result.SkillSummaryResult;
import dev.localllm.harness.application.dto.result.StoppedModelResult;
import dev.localllm.harness.application.dto.result.ThinkingToggleResult;
import dev.localllm.harness.application.dto.result.ToolCallResult;
import dev.localllm.harness.application.dto.result.ToolSummaryResult;
import dev.localllm.harness.application.model.ApprovalDecision;
import dev.localllm.harness.application.model.InitOutcome;
import dev.localllm.harness.application.model.InstructionScope;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.PromptSectionKind;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SkillSource;
import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocol;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocolException;
import dev.localllm.harness.infrastructure.in.rpc.dto.ApprovalRespondResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.CompactionDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ContextUsageDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.HistoryMessageDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.InitializeResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryDeleteResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryEntryDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryExportResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryToggleDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ModelListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.ModelSummaryDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProjectInitResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderSummaryDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.PurgeResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.RunningModelDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.RunningModelListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.SavedAnswerDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionDeleteResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionExportParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionExportResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionHistoryResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionStateDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionSummaryDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.SkillDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.SkillsListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.StoppedModelDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ThinkingResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.ToolCallDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ToolListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.ToolSummaryDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnCancelResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnSendResult;
import dev.localllm.harness.infrastructure.in.shared.SessionMode;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Converts between the protocol records and the application commands, queries and results.
 *
 * <p>Enumerations go over the wire in lower case: {@code ollama}, {@code accept-edits},
 * {@code tool_result}; time as ISO-8601 in UTC. A wire value that names no constant is an
 * {@link RpcProtocol#INVALID_PARAMS} error.
 */
@Mapper(nullValueCheckStrategy = NullValueCheckStrategy.ALWAYS)
public interface RpcMapper {

  // ---- commands and queries ----

  /**
   * Builds the query for the provider list.
   *
   * @param activeProvider provider to mark as active
   * @return criteria
   */
  @Mapping(target = "activeProvider", source = "activeProvider")
  ListProvidersCriteria toListProvidersCriteria(ProviderId activeProvider);

  /**
   * Builds the command that starts a session.
   *
   * @param state conversation that gets the session
   * @return command
   */
  StartSessionCommand toStartSessionCommand(SessionState state);

  /**
   * Builds the command that finds a stored session.
   *
   * @param workingDirectory project directory
   * @param reference session id, its prefix, or empty for the latest session
   * @return command
   */
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "reference", source = "reference")
  ResumeSessionCommand toResumeSessionCommand(Path workingDirectory, String reference);

  /**
   * Builds the query for the stored sessions of a directory. Written by hand: MapStruct takes a
   * single {@link Path} parameter for an iterable source.
   *
   * @param workingDirectory project directory
   * @return criteria
   */
  default ListSessionsCriteria toListSessionsCriteria(Path workingDirectory) {
    return new ListSessionsCriteria(workingDirectory);
  }

  /**
   * Builds the query for the history of a session.
   *
   * @param sessionId stored session
   * @return criteria
   */
  @Mapping(target = "sessionId", source = "sessionId")
  SessionHistoryCriteria toSessionHistoryCriteria(SessionId sessionId);

  /**
   * Builds the query for the work of an agent.
   *
   * @param sessionId stored chat that ran the agent
   * @param callId id of the {@code agent_run} call
   * @return criteria
   */
  @Mapping(target = "sessionId", source = "sessionId")
  @Mapping(target = "callId", source = "callId")
  SubAgentHistoryCriteria toSubAgentHistoryCriteria(SessionId sessionId, String callId);

  /**
   * Builds the command that deletes one stored session.
   *
   * @param sessionId session to delete
   * @param currentSessionId session in use, {@code null} when there is none
   * @return command
   */
  @Mapping(target = "sessionId", source = "sessionId")
  @Mapping(target = "currentSessionId", source = "currentSessionId")
  DeleteSessionCommand toDeleteSessionCommand(
      SessionId sessionId, @Nullable SessionId currentSessionId);

  /**
   * Builds the command that deletes the sessions of a directory.
   *
   * @param workingDirectory project directory
   * @param currentSessionId session to keep, {@code null} when there is none
   * @return command
   */
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "currentSessionId", source = "currentSessionId")
  PurgeSessionsCommand toPurgeSessionsCommand(
      Path workingDirectory, @Nullable SessionId currentSessionId);

  /**
   * Builds the command that compacts the current session.
   *
   * @param state conversation with a session
   * @return command
   */
  CompactSessionCommand toCompactSessionCommand(SessionState state);

  /**
   * Builds the command that selects a provider.
   *
   * @param provider requested provider
   * @return command
   */
  @Mapping(target = "provider", source = "provider")
  SwitchProviderCommand toSwitchProviderCommand(ProviderId provider);

  /**
   * Builds the command that validates a model of the provider of the conversation.
   *
   * @param state conversation
   * @param model requested model tag
   * @return command
   */
  @Mapping(target = "provider", source = "state.provider")
  @Mapping(target = "model", source = "model")
  SwitchModelCommand toSwitchModelCommand(SessionState state, String model);

  /**
   * Builds the query for the models of a provider.
   *
   * @param provider provider of the conversation
   * @param namePrefix name filter, empty for every model
   * @return criteria
   */
  @Mapping(target = "provider", source = "provider")
  @Mapping(target = "namePrefix", source = "namePrefix")
  ListModelsCriteria toListModelsCriteria(ProviderId provider, String namePrefix);

  /**
   * Builds the query for the loaded models.
   *
   * @param namePrefix name filter, empty for every model
   * @return criteria
   */
  @Mapping(target = "namePrefix", source = "namePrefix")
  ListRunningModelsCriteria toListRunningModelsCriteria(String namePrefix);

  /**
   * Builds the command that unloads a model.
   *
   * @param target model name or process id
   * @return command
   */
  @Mapping(target = "target", source = "target")
  StopModelCommand toStopModelCommand(String target);

  /**
   * Builds the command that turns thinking on or off for the model of the conversation.
   *
   * @param state conversation
   * @param enabled requested flag
   * @return command
   */
  @Mapping(target = "provider", source = "state.provider")
  @Mapping(target = "model", source = "state.model")
  @Mapping(target = "enabled", source = "enabled")
  ToggleThinkingCommand toToggleThinkingCommand(SessionState state, boolean enabled);

  /**
   * Builds the query for the available tools.
   *
   * @param namePrefix name filter, empty for every tool
   * @return criteria
   */
  @Mapping(target = "namePrefix", source = "namePrefix")
  ListToolsCriteria toListToolsCriteria(String namePrefix);

  /**
   * Builds the query for the context usage of the current session.
   *
   * @param state conversation with a session
   * @return criteria
   */
  ContextUsageCriteria toContextUsageCriteria(SessionState state);

  /**
   * Converts the session mode into the mode of the system prompt.
   *
   * @param mode session mode
   * @return the agent prompt for every mode with tools
   */
  @ValueMapping(source = "CHAT", target = "CHAT")
  @ValueMapping(source = MappingConstants.ANY_REMAINING, target = "AGENT")
  PromptMode toPromptMode(SessionMode mode);

  /**
   * Converts the session mode into the permissions of an agent turn.
   *
   * @param mode session mode
   * @return permission mode of the same name; a chat has no permissions to act without asking
   */
  @ValueMapping(source = "CHAT", target = "MANUAL")
  PermissionMode toPermissionMode(SessionMode mode);

  /**
   * Converts the permissions chosen with a plan into the session mode.
   *
   * @param mode permission mode
   * @return session mode of the same name
   */
  SessionMode toSessionMode(PermissionMode mode);

  /**
   * Reads the answer of the user from its wire name, case ignored.
   *
   * @param answer {@code allow}, {@code always_allow} or {@code reject}
   * @param comment reason of a rejection, may be absent
   * @return the decision
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} for another answer
   */
  default ApprovalDecision toApprovalDecision(String answer, @Nullable String comment) {
    return switch (answer.strip().toLowerCase(Locale.ROOT)) {
      case "allow" -> ApprovalDecision.allow();
      case "always_allow" -> ApprovalDecision.alwaysAllow();
      case "reject" -> ApprovalDecision.reject(comment == null ? "" : comment.strip());
      default -> throw new RpcProtocolException(RpcProtocol.INVALID_PARAMS,
          "Неизвестный ответ " + answer + ". Доступны: allow, always_allow, reject", null);
    };
  }

  /**
   * Builds the result of {@code approval.respond}. Written by hand: MapStruct does not map from a
   * primitive parameter.
   *
   * @param accepted whether the question was still open
   * @return protocol record
   */
  default ApprovalRespondResult toApprovalRespondResult(boolean accepted) {
    return new ApprovalRespondResult(accepted);
  }

  /**
   * Builds the command that saves the last answer of the current session.
   *
   * @param state conversation with a session
   * @param path file to write
   * @param skipCurrentTurn whether to skip the answer of the running turn
   * @return command
   */
  @Mapping(target = "sessionId", source = "state.sessionId")
  @Mapping(target = "workingDirectory", source = "state.workingDirectory")
  @Mapping(target = "path", source = "path")
  @Mapping(target = "skipCurrentTurn", source = "skipCurrentTurn")
  SaveAnswerCommand toSaveAnswerCommand(SessionState state, String path, boolean skipCurrentTurn);

  /**
   * Builds the command that exports a stored session.
   *
   * @param sessionId session to export
   * @param params export params; reasoning is left out and tool calls are kept by default
   * @return command
   */
  @Mapping(target = "sessionId", source = "sessionId")
  @Mapping(target = "path", source = "params.path")
  @Mapping(target = "includeThinking",
      expression = "java(Boolean.TRUE.equals(params.includeThinking()))")
  @Mapping(target = "includeTools",
      expression = "java(!Boolean.FALSE.equals(params.includeTools()))")
  @Mapping(target = "includeMemory",
      expression = "java(Boolean.TRUE.equals(params.includeMemory()))")
  @Mapping(target = "includeAgents",
      expression = "java(Boolean.TRUE.equals(params.includeAgents()))")
  ExportSessionCommand toExportSessionCommand(SessionId sessionId, SessionExportParams params);

  /**
   * Builds the command that exports the current session.
   *
   * @param state conversation with a session
   * @param params export params; reasoning is left out and tool calls are kept by default
   * @return command
   */
  @Mapping(target = "sessionId", source = "state.sessionId")
  @Mapping(target = "path", source = "params.path")
  @Mapping(target = "includeThinking",
      expression = "java(Boolean.TRUE.equals(params.includeThinking()))")
  @Mapping(target = "includeTools",
      expression = "java(!Boolean.FALSE.equals(params.includeTools()))")
  @Mapping(target = "includeMemory",
      expression = "java(Boolean.TRUE.equals(params.includeMemory()))")
  @Mapping(target = "includeAgents",
      expression = "java(Boolean.TRUE.equals(params.includeAgents()))")
  ExportSessionCommand toExportSessionCommand(SessionState state, SessionExportParams params);

  /**
   * Builds the command of a chat turn.
   *
   * @param state conversation with a session, as it was when the turn started
   * @param text user message with the mentioned files attached
   * @param userText what the user typed
   * @return command
   */
  @Mapping(target = "sessionId", source = "state.sessionId")
  @Mapping(target = "workingDirectory", source = "state.workingDirectory")
  @Mapping(target = "provider", source = "state.provider")
  @Mapping(target = "model", source = "state.model")
  @Mapping(target = "thinkingEnabled", source = "state.thinkingEnabled")
  @Mapping(target = "text", source = "text")
  @Mapping(target = "userText", source = "userText")
  SendMessageCommand toSendMessageCommand(SessionState state, String text, String userText);

  /**
   * Builds the command of an agent turn.
   *
   * @param state conversation with a session, as it was when the turn started
   * @param text user message with the mentioned files attached
   * @param userText what the user typed
   * @return command
   */
  @Mapping(target = "sessionId", source = "state.sessionId")
  @Mapping(target = "workingDirectory", source = "state.workingDirectory")
  @Mapping(target = "provider", source = "state.provider")
  @Mapping(target = "model", source = "state.model")
  @Mapping(target = "thinkingEnabled", source = "state.thinkingEnabled")
  @Mapping(target = "text", source = "text")
  @Mapping(target = "permissionMode", source = "state.mode")
  @Mapping(target = "userText", source = "userText")
  RunAgentTurnCommand toRunAgentTurnCommand(SessionState state, String text, String userText);

  /**
   * Builds the command that stops the running turn.
   *
   * @param sessionId session of the turn
   * @return command
   */
  @Mapping(target = "sessionId", source = "sessionId")
  CancelTurnCommand toCancelTurnCommand(SessionId sessionId);

  // ---- results ----

  /**
   * Takes the provider and its default model from a summary.
   *
   * @param summary provider summary
   * @return selected provider
   */
  ProviderResult toProviderResult(ProviderSummaryResult summary);

  /**
   * Converts a provider summary.
   *
   * @param summary provider summary
   * @return protocol record
   */
  ProviderSummaryDto toProviderSummaryDto(ProviderSummaryResult summary);

  /**
   * Converts the provider summaries.
   *
   * @param providers provider summaries
   * @return protocol records
   */
  List<ProviderSummaryDto> toProviderSummaryDtos(List<ProviderSummaryResult> providers);

  /**
   * Builds the result of {@code provider.list}.
   *
   * @param providers provider summaries
   * @return protocol record
   */
  default ProviderListResult toProviderListResult(List<ProviderSummaryResult> providers) {
    return new ProviderListResult(toProviderSummaryDtos(providers));
  }

  /**
   * Converts the conversation state.
   *
   * @param state conversation state
   * @return protocol record
   */
  @Mapping(target = "cwd", source = "workingDirectory")
  SessionStateDto toSessionStateDto(SessionState state);

  /**
   * Builds the result of {@code initialize}.
   *
   * @param protocolVersion protocol version of the harness
   * @param harnessVersion version of the harness
   * @param providers providers with their availability
   * @param state conversation state
   * @return protocol record
   */
  @Mapping(target = "protocolVersion", source = "protocolVersion")
  @Mapping(target = "harnessVersion", source = "harnessVersion")
  @Mapping(target = "providers", source = "providers")
  @Mapping(target = "state", source = "state")
  InitializeResult toInitializeResult(String protocolVersion, String harnessVersion,
      List<ProviderSummaryResult> providers, SessionState state);

  /**
   * Converts a stored session summary.
   *
   * @param summary session summary
   * @return protocol record
   */
  SessionSummaryDto toSessionSummaryDto(SessionSummaryResult summary);

  /**
   * Converts the stored session summaries.
   *
   * @param sessions session summaries
   * @return protocol records
   */
  List<SessionSummaryDto> toSessionSummaryDtos(List<SessionSummaryResult> sessions);

  /**
   * Builds the result of {@code session.list}.
   *
   * @param sessions session summaries, newest first
   * @return protocol record
   */
  default SessionListResult toSessionListResult(List<SessionSummaryResult> sessions) {
    return new SessionListResult(toSessionSummaryDtos(sessions));
  }

  /**
   * Converts a tool call of the history.
   *
   * @param call tool call
   * @return protocol record
   */
  ToolCallDto toToolCallDto(ToolCallResult call);

  /**
   * Converts a message of the history.
   *
   * @param message history message
   * @return protocol record
   */
  HistoryMessageDto toHistoryMessageDto(HistoryMessageResult message);

  /**
   * Converts the messages of the history.
   *
   * @param messages history messages
   * @return protocol records
   */
  List<HistoryMessageDto> toHistoryMessageDtos(List<HistoryMessageResult> messages);

  /**
   * Builds the result of {@code session.history}.
   *
   * @param messages history messages, oldest first
   * @return protocol record
   */
  default SessionHistoryResult toSessionHistoryResult(List<HistoryMessageResult> messages) {
    return new SessionHistoryResult(toHistoryMessageDtos(messages));
  }

  /**
   * Builds the result of {@code session.delete}.
   *
   * @param sessionId deleted session
   * @return protocol record
   */
  @Mapping(target = "sessionId", source = "sessionId")
  SessionDeleteResult toSessionDeleteResult(SessionId sessionId);

  /**
   * Converts the outcome of a purge.
   *
   * @param result purge outcome
   * @return protocol record
   */
  PurgeResult toPurgeResult(PurgedSessionsResult result);

  /**
   * Converts the outcome of a compaction.
   *
   * @param result compaction outcome
   * @return protocol record
   */
  CompactionDto toCompactionDto(CompactionResult result);

  /**
   * Converts a model summary.
   *
   * @param model model summary
   * @return protocol record
   */
  ModelSummaryDto toModelSummaryDto(ModelSummaryResult model);

  /**
   * Converts the model summaries.
   *
   * @param models model summaries
   * @return protocol records
   */
  List<ModelSummaryDto> toModelSummaryDtos(List<ModelSummaryResult> models);

  /**
   * Builds the result of {@code model.list}.
   *
   * @param models model summaries
   * @return protocol record
   */
  default ModelListResult toModelListResult(List<ModelSummaryResult> models) {
    return new ModelListResult(toModelSummaryDtos(models));
  }

  /**
   * Converts a loaded model.
   *
   * @param model loaded model
   * @return protocol record
   */
  RunningModelDto toRunningModelDto(RunningModelResult model);

  /**
   * Converts the loaded models.
   *
   * @param models loaded models
   * @return protocol records
   */
  List<RunningModelDto> toRunningModelDtos(List<RunningModelResult> models);

  /**
   * Builds the result of {@code model.running}.
   *
   * @param models loaded models
   * @return protocol record
   */
  default RunningModelListResult toRunningModelListResult(List<RunningModelResult> models) {
    return new RunningModelListResult(toRunningModelDtos(models));
  }

  /**
   * Converts an unloaded model.
   *
   * @param model unloaded model
   * @return protocol record
   */
  StoppedModelDto toStoppedModelDto(StoppedModelResult model);

  /**
   * Converts the thinking flag.
   *
   * @param result applied flag
   * @return protocol record
   */
  ThinkingResult toThinkingResult(ThinkingToggleResult result);

  /**
   * Converts a tool summary.
   *
   * @param tool tool summary
   * @return protocol record
   */
  ToolSummaryDto toToolSummaryDto(ToolSummaryResult tool);

  /**
   * Converts the tool summaries.
   *
   * @param tools tool summaries
   * @return protocol records
   */
  List<ToolSummaryDto> toToolSummaryDtos(List<ToolSummaryResult> tools);

  /**
   * Builds the result of {@code tools.list}.
   *
   * @param tools tool summaries
   * @return protocol record
   */
  default ToolListResult toToolListResult(List<ToolSummaryResult> tools) {
    return new ToolListResult(toToolSummaryDtos(tools));
  }

  /**
   * Converts the context usage.
   *
   * @param usage context usage
   * @return protocol record
   */
  ContextUsageDto toContextUsageDto(ContextUsageResult usage);

  /**
   * Converts a saved answer.
   *
   * @param saved saved answer
   * @return protocol record
   */
  SavedAnswerDto toSavedAnswerDto(SavedAnswerResult saved);

  /**
   * Asks for the memory of a session, or the whole memory.
   *
   * @param workingDirectory directory of the session; {@code null} for the whole memory
   * @return criteria
   */
  default ListMemoryCriteria toListMemoryCriteria(@Nullable Path workingDirectory) {
    return new ListMemoryCriteria(workingDirectory);
  }

  /**
   * Asks for the skills of a directory, or the global skills.
   *
   * @param workingDirectory directory of a session; {@code null} for the global skills
   * @return criteria
   */
  default ListSkillsCriteria toListSkillsCriteria(@Nullable Path workingDirectory) {
    return new ListSkillsCriteria(workingDirectory);
  }

  /**
   * Builds the call of a skill.
   *
   * @param workingDirectory directory of the session
   * @param name skill name
   * @param arguments text of the call, files already attached
   * @return criteria
   */
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "name", source = "name")
  @Mapping(target = "arguments", source = "arguments")
  ExpandSkillCriteria toExpandSkillCriteria(Path workingDirectory, String name, String arguments);

  /**
   * Converts the listed skills.
   *
   * @param skills skills
   * @return protocol record
   */
  default SkillsListResult toSkillsListResult(List<SkillSummaryResult> skills) {
    return new SkillsListResult(toSkillDtos(skills));
  }

  /**
   * Converts skills.
   *
   * @param skills skills
   * @return protocol records in the same order
   */
  List<SkillDto> toSkillDtos(List<SkillSummaryResult> skills);

  /**
   * Converts a skill.
   *
   * @param skill skill
   * @return protocol record
   */
  SkillDto toSkillDto(SkillSummaryResult skill);

  /**
   * Wire name of a skill source.
   *
   * @param source global or project
   * @return {@code global} or {@code project}
   */
  default String toWireName(SkillSource source) {
    return source.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Builds the command that saves a fact.
   *
   * @param scope who sees it
   * @param workingDirectory directory of the session
   * @param text the fact
   * @return add command
   */
  @Mapping(target = "scope", source = "scope")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "text", source = "text")
  @Mapping(target = "agent", ignore = true)
  AddMemoryCommand toAddMemoryCommand(MemoryScope scope, Path workingDirectory, String text);

  /**
   * Builds the command that changes an entry.
   *
   * @param reference full or short id
   * @param text new text
   * @return update command
   */
  @Mapping(target = "reference", source = "reference")
  @Mapping(target = "text", source = "text")
  UpdateMemoryCommand toUpdateMemoryCommand(String reference, String text);

  /**
   * Builds the command that removes an entry.
   *
   * @param reference full or short id
   * @return delete command
   */
  @Mapping(target = "reference", source = "reference")
  DeleteMemoryCommand toDeleteMemoryCommand(String reference);

  /**
   * Builds the command that exports the memory.
   *
   * @param workingDirectory directory of a session; {@code null} for the whole memory
   * @param baseDirectory directory a relative path is resolved against
   * @param path file to write; {@code null} for none
   * @return export command
   */
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "baseDirectory", source = "baseDirectory")
  @Mapping(target = "path", source = "path")
  ExportMemoryCommand toExportMemoryCommand(
      @Nullable Path workingDirectory, Path baseDirectory, @Nullable String path);

  /**
   * Converts a memory entry.
   *
   * @param entry entry
   * @return protocol record
   */
  MemoryEntryDto toMemoryEntryDto(MemoryEntryResult entry);

  /**
   * Converts the listed memory.
   *
   * @param entries entries
   * @param agentsShown whether the client can show the memory of agents apart from the shared one
   * @return protocol record
   */
  default MemoryListResult toMemoryListResult(
      List<MemoryEntryResult> entries, boolean agentsShown) {
    return new MemoryListResult(toMemoryEntryDtos(
        entries.stream().filter(entry -> agentsShown || entry.agent() == null).toList()));
  }

  /**
   * Converts memory entries.
   *
   * @param entries entries
   * @return protocol records in the same order
   */
  List<MemoryEntryDto> toMemoryEntryDtos(List<MemoryEntryResult> entries);

  /**
   * Describes a removed entry.
   *
   * @param entry removed entry
   * @return protocol record with its full id
   */
  MemoryDeleteResult toMemoryDeleteResult(MemoryEntryResult entry);

  /**
   * Converts exported memory.
   *
   * @param exported exported memory
   * @return protocol record
   */
  @Mapping(target = "path", source = "file")
  MemoryExportResult toMemoryExportResult(ExportedMemoryResult exported);

  /**
   * Names a memory scope on the wire.
   *
   * @param scope scope
   * @return lowercase name
   */
  default String toWireName(MemoryScope scope) {
    return scope.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Reads a memory scope; absent means global.
   *
   * @param name {@code global} or {@code project}
   * @return scope
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} for another name
   */
  default MemoryScope toMemoryScope(@Nullable String name) {
    if (name == null || name.isBlank()) {
      return MemoryScope.GLOBAL;
    }
    for (MemoryScope scope : MemoryScope.values()) {
      if (toWireName(scope).equalsIgnoreCase(name.strip())) {
        return scope;
      }
    }
    throw new RpcProtocolException(RpcProtocol.INVALID_PARAMS,
        "Неизвестная область памяти " + name + ". Доступны: global, project", null);
  }

  /**
   * Builds the command that switches the memory of the session.
   *
   * @param state conversation with the session
   * @param enabled new value
   * @return toggle command
   */
  @Mapping(target = "sessionId", source = "state.sessionId")
  @Mapping(target = "enabled", source = "enabled")
  ToggleMemoryCommand toToggleMemoryCommand(SessionState state, boolean enabled);

  /**
   * Converts the memory switch.
   *
   * @param result switch after the change
   * @return protocol record
   */
  MemoryToggleDto toMemoryToggleDto(MemoryToggleResult result);

  /**
   * Builds the command that writes the project rules.
   *
   * @param state conversation of the client
   * @return init command
   */
  @Mapping(target = "sessionId", source = "sessionId")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "provider", source = "provider")
  @Mapping(target = "model", source = "model")
  @Mapping(target = "thinkingEnabled", source = "thinkingEnabled")
  @Mapping(target = "toolsSupported", source = "toolsSupported")
  @Mapping(target = "permissionMode", source = "mode")
  InitProjectCommand toInitProjectCommand(SessionState state);

  /**
   * Asks for the rules file of the project of the conversation.
   *
   * @param state conversation of the client
   * @return criteria with its working directory
   */
  LocateProjectRulesCriteria toLocateProjectRulesCriteria(SessionState state);

  /**
   * Describes the agent turn started by {@code project.init}.
   *
   * @param turnId id of the turn
   * @param file project rules file
   * @return protocol record
   */
  @Mapping(target = "turnId", source = "turnId")
  @Mapping(target = "outcome", constant = "agent_turn")
  @Mapping(target = "path", source = "file")
  ProjectInitResult toProjectInitResult(String turnId, Path file);

  /**
   * Describes {@code project.init} done without a turn.
   *
   * @param result outcome of the use case
   * @return protocol record
   */
  @Mapping(target = "turnId", ignore = true)
  @Mapping(target = "path", source = "file")
  ProjectInitResult toProjectInitResult(InitProjectResult result);

  /**
   * Names an init outcome on the wire.
   *
   * @param outcome outcome
   * @return lowercase name
   */
  default String toWireName(InitOutcome outcome) {
    return outcome.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Converts an exported session.
   *
   * @param exported exported session
   * @return protocol record
   */
  @Mapping(target = "path", source = "file")
  SessionExportResult toSessionExportResult(ExportedSessionResult exported);

  /**
   * Builds the result of {@code turn.send}.
   *
   * @param turnId id of the started turn
   * @return protocol record
   */
  @Mapping(target = "turnId", source = "turnId")
  TurnSendResult toTurnSendResult(String turnId);

  /**
   * Builds the result of {@code turn.cancel}. Written by hand: MapStruct does not map from a
   * primitive parameter.
   *
   * @param cancelled whether the turn was running and was asked to stop
   * @return protocol record
   */
  default TurnCancelResult toTurnCancelResult(boolean cancelled) {
    return new TurnCancelResult(cancelled);
  }

  // ---- wire values ----

  /**
   * Wire name of a provider.
   *
   * @param provider provider
   * @return lower-case name
   */
  default String toWireName(ProviderId provider) {
    return provider.value();
  }

  /**
   * Wire name of a protocol of providers.
   *
   * @param kind protocol
   * @return {@code ollama}, {@code anthropic} or {@code openai-compatible}
   */
  default String toWireName(ProviderKind kind) {
    return kind.name().toLowerCase(Locale.ROOT).replace('_', '-');
  }

  /**
   * Wire name of a mode.
   *
   * @param mode mode
   * @return for example {@code accept-edits}
   */
  default String toWireName(SessionMode mode) {
    return mode.label();
  }

  /**
   * Wire name of a message role.
   *
   * @param role role
   * @return lower-case name, such as {@code tool_result}
   */
  default String toWireName(Role role) {
    return role.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Status of a turn as the protocol writes it.
   *
   * @param status how the turn ended
   * @return {@code completed}, {@code cancelled} or {@code interrupted}
   */
  default String toWireName(TurnStatus status) {
    return status.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Wire name of a part of the request.
   *
   * @param kind part of the request
   * @return {@code base}, {@code instructions} or {@code history}
   */
  default String toWireName(PromptSectionKind kind) {
    return kind.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Wire name of a rules file scope.
   *
   * @param scope where the file applies
   * @return {@code global} or {@code project}
   */
  default String toWireName(InstructionScope scope) {
    return scope.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Wire name of a tool source.
   *
   * @param source tool source
   * @return {@code builtin} or {@code mcp}
   */
  default String toWireName(ToolSource source) {
    return source.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Session id as text.
   *
   * @param sessionId session id
   * @return UUID text
   */
  default String toText(SessionId sessionId) {
    return sessionId.value().toString();
  }

  /**
   * Path as text.
   *
   * @param path path
   * @return path text
   */
  default String toText(Path path) {
    return path.toString();
  }

  /**
   * Time as ISO-8601 text in UTC.
   *
   * @param instant time
   * @return text such as {@code 2026-10-29T10:00:00Z}
   */
  default String toText(Instant instant) {
    return instant.toString();
  }

  /**
   * Reads a provider from its wire name, case ignored.
   *
   * @param name {@code ollama} or {@code anthropic}
   * @return provider
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} for another name
   */
  default ProviderId toProvider(String name) {
    try {
      return ProviderId.of(name);
    } catch (IllegalArgumentException e) {
      throw new RpcProtocolException(RpcProtocol.INVALID_PARAMS,
          "Неизвестный провайдер " + name + ". Доступны: ollama, anthropic", null);
    }
  }

  /**
   * Reads a mode from its wire name, case ignored.
   *
   * @param name label of a mode, or {@code agent} for {@code AUTO}
   * @return mode
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} for another name
   */
  default SessionMode toMode(String name) {
    return SessionMode.find(name.strip()).orElseThrow(() -> new RpcProtocolException(
        RpcProtocol.INVALID_PARAMS,
        "Неизвестный режим " + name + ". Доступны: chat, plan, manual, accept-edits, auto", null));
  }

  /**
   * Reads a full session id.
   *
   * @param text UUID text
   * @return session id
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} if it is not a UUID
   */
  default SessionId toSessionId(String text) {
    try {
      return new SessionId(UUID.fromString(text.strip()));
    } catch (IllegalArgumentException e) {
      throw new RpcProtocolException(RpcProtocol.INVALID_PARAMS,
          "sessionId должен быть полным идентификатором сессии: " + text, null);
    }
  }
}
