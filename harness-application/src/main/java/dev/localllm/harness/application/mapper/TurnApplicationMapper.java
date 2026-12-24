package dev.localllm.harness.application.mapper;

import java.nio.file.Path;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import org.mapstruct.ValueMapping;

import dev.localllm.harness.application.dto.command.DeleteMemoryCommand;
import dev.localllm.harness.application.dto.command.InitProjectCommand;
import dev.localllm.harness.application.dto.command.RunAgentTurnCommand;
import dev.localllm.harness.application.dto.command.SendMessageCommand;
import dev.localllm.harness.application.dto.command.ToggleMemoryCommand;
import dev.localllm.harness.application.dto.command.ToggleThinkingCommand;
import dev.localllm.harness.application.dto.query.LocateProjectRulesCriteria;
import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.ContextSectionResult;
import dev.localllm.harness.application.dto.result.ContextUsageResult;
import dev.localllm.harness.application.dto.result.EngineUsageResult;
import dev.localllm.harness.application.dto.result.ExpandedSkillResult;
import dev.localllm.harness.application.dto.result.ExportedMemoryResult;
import dev.localllm.harness.application.dto.result.ExportedSessionResult;
import dev.localllm.harness.application.dto.result.HistoryMessageResult;
import dev.localllm.harness.application.dto.result.InitProjectResult;
import dev.localllm.harness.application.dto.result.InstructionFileResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;
import dev.localllm.harness.application.dto.result.MemoryToggleResult;
import dev.localllm.harness.application.dto.result.ModelSummaryResult;
import dev.localllm.harness.application.dto.result.ProviderResult;
import dev.localllm.harness.application.dto.result.ProviderSummaryResult;
import dev.localllm.harness.application.dto.result.PurgedSessionsResult;
import dev.localllm.harness.application.dto.result.RunningModelResult;
import dev.localllm.harness.application.dto.result.SavedAnswerResult;
import dev.localllm.harness.application.dto.result.SessionResult;
import dev.localllm.harness.application.dto.result.SessionSummaryResult;
import dev.localllm.harness.application.dto.result.SkillContentResult;
import dev.localllm.harness.application.dto.result.SkillSummaryResult;
import dev.localllm.harness.application.dto.result.StoppedModelResult;
import dev.localllm.harness.application.dto.result.ThinkingToggleResult;
import dev.localllm.harness.application.dto.result.ToolCallResult;
import dev.localllm.harness.application.dto.result.ToolSummaryResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.CompactionOutcome;
import dev.localllm.harness.application.model.ContextUsage;
import dev.localllm.harness.application.model.EngineUsage;
import dev.localllm.harness.application.model.InitOutcome;
import dev.localllm.harness.application.model.InstructionFile;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.MemoryChangeAction;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.ModelCapability;
import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.PromptSectionKind;
import dev.localllm.harness.application.model.ProviderInfo;
import dev.localllm.harness.application.model.RunningModelInfo;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.model.Skill;
import dev.localllm.harness.application.model.SkillDescriptor;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.ToolTurn;

/**
 * Converts core models into use case results.
 */
@Mapper(imports = {ModelCapability.class, ChatCompletion.class, Role.class})
public interface TurnApplicationMapper {

  /**
   * Flattens a model turn into its result.
   *
   * @param completion outcome of the turn
   * @return turn result
   */
  @Mapping(target = "promptTokens", source = "usage.promptTokens")
  @Mapping(target = "completionTokens", source = "usage.completionTokens")
  TurnResult toTurnResult(ChatCompletion completion);

  /**
   * Converts installed model metadata into its summary, without the process.
   *
   * @param model model metadata
   * @return model summary
   */
  @Mapping(target = "pid", ignore = true)
  @Mapping(
      target = "thinkingSupported",
      expression = "java(model.capabilities().contains(ModelCapability.THINKING))")
  @Mapping(
      target = "toolsSupported",
      expression = "java(model.capabilities().contains(ModelCapability.TOOLS))")
  ModelSummaryResult toModelSummary(ModelInfo model);

  /**
   * Converts installed model metadata into its summary with the process serving the model.
   *
   * @param model model metadata
   * @param pid process identifier; {@code null} if not loaded or unknown
   * @return model summary
   */
  @Mapping(
      target = "thinkingSupported",
      expression = "java(model.capabilities().contains(ModelCapability.THINKING))")
  @Mapping(
      target = "toolsSupported",
      expression = "java(model.capabilities().contains(ModelCapability.TOOLS))")
  @Mapping(target = "pid", source = "pid")
  ModelSummaryResult toModelSummary(ModelInfo model, @Nullable Long pid);

  /**
   * Converts an available provider into the result of switching to it.
   *
   * @param provider provider state
   * @return switch result
   */
  ProviderResult toProviderResult(ProviderInfo provider);

  /**
   * Converts a provider into its summary.
   *
   * @param info provider state
   * @param activeProvider provider of the current session
   * @return provider summary
   */
  @Mapping(target = "provider", source = "info.provider")
  @Mapping(target = "available", source = "info.available")
  @Mapping(target = "defaultModel", source = "info.defaultModel")
  @Mapping(target = "active", expression = "java(info.provider().equals(activeProvider))")
  ProviderSummaryResult toProviderSummary(ProviderInfo info, ProviderId activeProvider);

  /**
   * Converts a loaded model into its result.
   *
   * @param model loaded model
   * @return loaded model result
   */
  RunningModelResult toRunningModelResult(RunningModelInfo model);

  /**
   * Converts an unloaded model into the result of stopping it.
   *
   * @param model model as it was loaded
   * @return stopped model result
   */
  StoppedModelResult toStoppedModelResult(RunningModelInfo model);

  /**
   * Wraps a session identifier into the session result.
   *
   * @param sessionId new session identifier
   * @return session result
   */
  @Mapping(target = "sessionId", source = "sessionId")
  SessionResult toSessionResult(SessionId sessionId);

  /**
   * Converts an accepted toggle request into its result.
   *
   * @param command validated toggle request
   * @return toggle result
   */
  ThinkingToggleResult toThinkingToggleResult(ToggleThinkingCommand command);

  /**
   * Converts stored session metadata into its summary.
   *
   * @param session session metadata
   * @return session summary without the switches
   */
  @Mapping(target = "memoryEnabled", ignore = true)
  @Mapping(target = "knowledgeEnabled", ignore = true)
  @Mapping(target = "agentAutostart", ignore = true)
  SessionSummaryResult toSessionSummary(SessionInfo session);

  /**
   * Describes a resumed session with its stored switches.
   *
   * @param session session metadata
   * @param memoryEnabled stored memory switch, {@code null} if never stored
   * @param knowledgeEnabled stored knowledge base switch, {@code null} if never stored
   * @param agentAutostart stored autostart switch, {@code null} if never stored
   * @return session summary
   */
  @Mapping(target = "memoryEnabled", source = "memoryEnabled")
  @Mapping(target = "knowledgeEnabled", source = "knowledgeEnabled")
  @Mapping(target = "agentAutostart", source = "agentAutostart")
  SessionSummaryResult toResumedSession(SessionInfo session, @Nullable Boolean memoryEnabled,
      @Nullable Boolean knowledgeEnabled, @Nullable Boolean agentAutostart);

  /**
   * Describes the memory switch after a change.
   *
   * @param command accepted change
   * @return toggle result
   */
  MemoryToggleResult toMemoryToggleResult(ToggleMemoryCommand command);

  /**
   * Describes a change of the memory made by the model.
   *
   * @param action saved or forgotten
   * @param entry the entry
   * @return the change
   */
  MemoryChangeResult toMemoryChangeResult(MemoryChangeAction action, MemoryEntryResult entry);

  /**
   * Builds the command that removes an entry.
   *
   * @param entry entry to remove
   * @return delete command
   */
  @Mapping(target = "reference", expression = "java(entry.id().toString())")
  DeleteMemoryCommand toDeleteMemoryCommand(MemoryEntry entry);

  /**
   * Lists skills for the user.
   *
   * @param skills skills of a session
   * @return summaries in the same order
   */
  List<SkillSummaryResult> toSkillSummaryResults(List<SkillDescriptor> skills);

  /**
   * Describes a skill for the user.
   *
   * @param skill the skill
   * @return summary
   */
  @Mapping(target = "path", source = "directory")
  SkillSummaryResult toSkillSummaryResult(SkillDescriptor skill);

  /**
   * Describes a loaded skill.
   *
   * @param skill the skill
   * @return instructions, folder and files
   */
  @Mapping(target = "name", source = "descriptor.name")
  @Mapping(target = "source", source = "descriptor.source")
  @Mapping(target = "path", source = "descriptor.directory")
  SkillContentResult toSkillContentResult(Skill skill);

  /**
   * Wraps the message of a skill call.
   *
   * @param text the call and the instructions
   * @return result
   */
  @Mapping(target = "text", source = "text")
  ExpandedSkillResult toExpandedSkillResult(String text);

  /**
   * Builds the tool turn of an agent request.
   *
   * @param command agent request
   * @param mode mode of the system prompt
   * @return the turn
   */
  @Mapping(target = "sessionId", source = "command.sessionId")
  @Mapping(target = "workingDirectory", source = "command.workingDirectory")
  @Mapping(target = "provider", source = "command.provider")
  @Mapping(target = "model", source = "command.model")
  @Mapping(target = "text", source = "command.text")
  @Mapping(target = "thinkingEnabled", source = "command.thinkingEnabled")
  @Mapping(target = "memoryEnabled", source = "command.memoryEnabled")
  @Mapping(target = "knowledgeEnabled", source = "command.knowledgeEnabled")
  @Mapping(target = "userText", source = "command.userText")
  @Mapping(target = "agentAutostart", source = "command.agentAutostart")
  @Mapping(target = "mode", source = "mode")
  @Mapping(target = "permissionMode", source = "command.permissionMode")
  @Mapping(target = "profile", ignore = true)
  ToolTurn toToolTurn(RunAgentTurnCommand command, PromptMode mode);

  /**
   * Builds the tool turn of a chat message answered with the context tools.
   *
   * @param command chat message
   * @param mode mode of the system prompt
   * @return the turn
   */
  @Mapping(target = "sessionId", source = "command.sessionId")
  @Mapping(target = "workingDirectory", source = "command.workingDirectory")
  @Mapping(target = "provider", source = "command.provider")
  @Mapping(target = "model", source = "command.model")
  @Mapping(target = "text", source = "command.text")
  @Mapping(target = "thinkingEnabled", source = "command.thinkingEnabled")
  @Mapping(target = "memoryEnabled", source = "command.memoryEnabled")
  @Mapping(target = "knowledgeEnabled", source = "command.knowledgeEnabled")
  @Mapping(target = "userText", source = "command.userText")
  @Mapping(target = "agentAutostart", source = "command.agentAutostart")
  @Mapping(target = "mode", source = "mode")
  // Chat turns get the context tools only, which no mode asks about.
  @Mapping(target = "permissionMode", constant = "MANUAL")
  @Mapping(target = "profile", ignore = true)
  ToolTurn toToolTurn(SendMessageCommand command, PromptMode mode);

  /**
   * Builds the next turn of the same session.
   *
   * @param turn the turn before
   * @param text the next message
   * @return the turn with that message
   */
  @Mapping(target = "text", source = "text")
  ToolTurn toNextTurn(ToolTurn turn, String text);

  /**
   * Converts a compaction outcome into its result.
   *
   * @param outcome compaction outcome
   * @return compaction result
   */
  CompactionResult toCompactionResult(CompactionOutcome outcome);

  /**
   * Converts a context measurement into its result.
   *
   * @param usage measured usage
   * @param sections tokens of the request parts
   * @param instructions rules files in the system prompt
   * @param engine what the agent engine reported; {@code null} for an estimate
   * @return usage result
   */
  @Mapping(target = "usedTokens", source = "usage.usedTokens")
  @Mapping(target = "budgetTokens", source = "usage.budgetTokens")
  @Mapping(target = "percent", source = "usage.percent")
  @Mapping(target = "sections", source = "sections")
  @Mapping(target = "instructions", source = "instructions")
  @Mapping(target = "engine", source = "engine")
  ContextUsageResult toContextUsageResult(ContextUsage usage,
      List<ContextSectionResult> sections, List<InstructionFileResult> instructions,
      @Nullable EngineUsageResult engine);

  /**
   * Describes what an agent engine reported about the context.
   *
   * @param usage counters of the engine
   * @return the result
   */
  EngineUsageResult toEngineUsageResult(EngineUsage usage);

  /**
   * Describes the estimated tokens of one part of the request.
   *
   * @param kind part of the request
   * @param tokens estimated tokens
   * @return section result
   */
  @Mapping(target = "kind", source = "kind")
  @Mapping(target = "tokens", source = "tokens")
  ContextSectionResult toContextSectionResult(PromptSectionKind kind, Integer tokens);

  /**
   * Converts the rules files of the system prompt.
   *
   * @param files rules files
   * @return file results
   */
  List<InstructionFileResult> toInstructionFileResults(List<InstructionFile> files);

  /**
   * Converts a tool description into its summary.
   *
   * @param tool tool description
   * @return tool summary
   */
  ToolSummaryResult toToolSummary(ToolSpec tool);

  /**
   * Describes a written answer file.
   *
   * @param file absolute path of the file
   * @param characters length of the saved text
   * @return saved answer result
   */
  @Mapping(target = "file", source = "file")
  @Mapping(target = "characters", source = "characters")
  SavedAnswerResult toSavedAnswerResult(Path file, int characters);

  /**
   * Describes a memory entry.
   *
   * @param entry stored entry
   * @return entry result
   */
  @Mapping(target = "id", expression = "java(entry.id().toString())")
  @Mapping(target = "shortId", expression = "java(entry.id().shortId())")
  MemoryEntryResult toMemoryEntryResult(MemoryEntry entry);

  /**
   * Describes memory entries.
   *
   * @param entries stored entries
   * @return entry results in the same order
   */
  List<MemoryEntryResult> toMemoryEntryResults(List<MemoryEntry> entries);

  /**
   * Describes exported memory.
   *
   * @param markdown the document
   * @param file written file, {@code null} if none was requested
   * @return export result
   */
  @Mapping(target = "markdown", source = "markdown")
  @Mapping(target = "file", source = "file")
  ExportedMemoryResult toExportedMemoryResult(String markdown, @Nullable Path file);

  /**
   * Builds the agent turn that studies the project.
   *
   * @param command init request with the session and the model
   * @param text request to the model
   * @return agent turn command
   */
  @Mapping(target = "sessionId", source = "command.sessionId")
  @Mapping(target = "workingDirectory", source = "command.workingDirectory")
  @Mapping(target = "provider", source = "command.provider")
  @Mapping(target = "model", source = "command.model")
  @Mapping(target = "thinkingEnabled", source = "command.thinkingEnabled")
  @Mapping(target = "text", source = "text")
  @Mapping(target = "permissionMode", source = "command.permissionMode",
      qualifiedByName = "writingMode")
  // The request is written by the harness: the user has named no agent.
  @Mapping(target = "userText", constant = "")
  @Mapping(target = "agentAutostart", source = "command.agentAutostart")
  RunAgentTurnCommand toRunAgentTurnCommand(InitProjectCommand command, String text);

  /**
   * Mode of a turn that has to change a file.
   *
   * @param mode mode of the session
   * @return the same mode, {@code MANUAL} instead of {@code PLAN}
   */
  @Named("writingMode")
  @ValueMapping(source = "PLAN", target = "MANUAL")
  PermissionMode toWritingMode(PermissionMode mode);

  /**
   * Asks for the rules file of the project being initialized.
   *
   * @param command init request
   * @return criteria with the project directory
   */
  LocateProjectRulesCriteria toLocateProjectRulesCriteria(InitProjectCommand command);

  /**
   * Describes the outcome of {@code /init}.
   *
   * @param outcome what was done
   * @param file project rules file
   * @param turn agent turn, {@code null} if none ran
   * @return init result
   */
  @Mapping(target = "outcome", source = "outcome")
  @Mapping(target = "file", source = "file")
  @Mapping(target = "turn", source = "turn")
  InitProjectResult toInitProjectResult(
      InitOutcome outcome, Path file, @Nullable TurnResult turn);

  /**
   * Describes an exported session.
   *
   * @param markdown exported document
   * @param file absolute path of the written file; {@code null} if none was written
   * @return exported session result
   */
  @Mapping(target = "markdown", source = "markdown")
  @Mapping(target = "file", source = "file")
  ExportedSessionResult toExportedSessionResult(String markdown, @Nullable Path file);

  /**
   * Describes deleted sessions.
   *
   * @param deletedCount number of deleted sessions
   * @return purge result
   */
  @Mapping(target = "deletedCount", source = "deletedCount")
  PurgedSessionsResult toPurgedSessionsResult(Integer deletedCount);

  /**
   * Converts a stored message into a history entry. An assistant message gets the status of its
   * turn, read from the marker of a cut-short answer, and loses the marker.
   *
   * @param message stored message
   * @return history entry
   */
  @Mapping(target = "content", expression = "java(message.role() == Role.ASSISTANT"
      + " ? ChatCompletion.storedAnswer(message.content()) : message.content())")
  @Mapping(target = "status", expression = "java(message.role() == Role.ASSISTANT"
      + " ? ChatCompletion.storedStatus(message.content()) : null)")
  HistoryMessageResult toHistoryMessage(ChatMessage message);

  /**
   * Converts a stored tool call.
   *
   * @param call stored tool call
   * @return tool call entry
   */
  @Mapping(target = "callId", source = "id")
  @Mapping(target = "arguments", source = "argumentsJson")
  ToolCallResult toToolCallResult(ToolCall call);
}
