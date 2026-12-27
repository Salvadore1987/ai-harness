package dev.localllm.harness.infrastructure.in.cli.mapper;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ValueMapping;

import dev.localllm.harness.application.dto.command.AddMemoryCommand;
import dev.localllm.harness.application.dto.command.CancelTurnCommand;
import dev.localllm.harness.application.dto.command.CompactSessionCommand;
import dev.localllm.harness.application.dto.command.DeleteMemoryCommand;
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
import dev.localllm.harness.application.dto.command.ToggleAgentAutostartCommand;
import dev.localllm.harness.application.dto.command.ToggleMemoryCommand;
import dev.localllm.harness.application.dto.command.ToggleThinkingCommand;
import dev.localllm.harness.application.dto.query.ContextUsageCriteria;
import dev.localllm.harness.application.dto.query.ExpandSkillCriteria;
import dev.localllm.harness.application.dto.query.ListInstructionsCriteria;
import dev.localllm.harness.application.dto.query.ListAgentsCriteria;
import dev.localllm.harness.application.dto.query.ListMemoryCriteria;
import dev.localllm.harness.application.dto.query.ListModelsCriteria;
import dev.localllm.harness.application.dto.query.ListProvidersCriteria;
import dev.localllm.harness.application.dto.query.ListRunningModelsCriteria;
import dev.localllm.harness.application.dto.query.ListSessionsCriteria;
import dev.localllm.harness.application.dto.query.ListSkillsCriteria;
import dev.localllm.harness.application.dto.query.ListToolsCriteria;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.infrastructure.in.shared.SessionMode;
import dev.localllm.harness.infrastructure.in.shared.SessionState;
import dev.localllm.harness.infrastructure.out.console.StatusLine;

/**
 * Builds use case commands and queries from REPL input and the CLI state.
 */
@Mapper
public interface ReplCliMapper {

  /**
   * Builds the command for a chat turn.
   *
   * @param session CLI state with session, directory, model and thinking flag
   * @param text user message, with file mentions already expanded
   * @param userText what the user typed
   * @return send command
   */
  @Mapping(target = "sessionId", source = "session.sessionId")
  @Mapping(target = "workingDirectory", source = "session.workingDirectory")
  @Mapping(target = "provider", source = "session.provider")
  @Mapping(target = "model", source = "session.model")
  @Mapping(target = "thinkingEnabled", source = "session.thinkingEnabled")
  @Mapping(target = "text", source = "text")
  @Mapping(target = "userText", source = "userText")
  SendMessageCommand toSendMessageCommand(SessionState session, String text,
      String userText);

  /**
   * Builds the command for an agent turn.
   *
   * @param session CLI state with session, directory, model and thinking flag
   * @param text user message, with file mentions already expanded
   * @param userText what the user typed
   * @return agent command
   */
  @Mapping(target = "sessionId", source = "session.sessionId")
  @Mapping(target = "workingDirectory", source = "session.workingDirectory")
  @Mapping(target = "provider", source = "session.provider")
  @Mapping(target = "model", source = "session.model")
  @Mapping(target = "thinkingEnabled", source = "session.thinkingEnabled")
  @Mapping(target = "text", source = "text")
  @Mapping(target = "permissionMode", source = "session.mode")
  @Mapping(target = "userText", source = "userText")
  RunAgentTurnCommand toRunAgentTurnCommand(SessionState session, String text,
      String userText);

  /**
   * Builds the command that switches the autostart of the agents.
   *
   * @param session CLI state with the session
   * @param enabled new value
   * @return toggle command
   */
  @Mapping(target = "sessionId", source = "session.sessionId")
  @Mapping(target = "enabled", source = "enabled")
  ToggleAgentAutostartCommand toToggleAgentAutostartCommand(SessionState session,
      boolean enabled);

  /**
   * Builds the command that writes the project rules.
   *
   * @param session CLI state
   * @return init command
   */
  @Mapping(target = "sessionId", source = "sessionId")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "provider", source = "provider")
  @Mapping(target = "model", source = "model")
  @Mapping(target = "thinkingEnabled", source = "thinkingEnabled")
  @Mapping(target = "toolsSupported", source = "toolsSupported")
  @Mapping(target = "permissionMode", source = "mode")
  InitProjectCommand toInitProjectCommand(SessionState session);

  /**
   * Converts the session mode into the permissions of an agent turn.
   *
   * @param mode session mode
   * @return permission mode of the same name; a chat has no permissions to act without asking
   */
  @ValueMapping(source = "CHAT", target = "MANUAL")
  PermissionMode toPermissionMode(SessionMode mode);

  /**
   * Converts the permissions chosen during a turn into the session mode.
   *
   * @param mode permission mode
   * @return session mode of the same name
   */
  SessionMode toSessionMode(PermissionMode mode);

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
   * Asks for the memory the session sees.
   *
   * @param session CLI state with the working directory
   * @return criteria
   */
  ListMemoryCriteria toListMemoryCriteria(SessionState session);

  /**
   * Asks for the agents the session sees.
   *
   * @param session CLI state with the working directory
   * @return criteria
   */
  ListAgentsCriteria toListAgentsCriteria(SessionState session);

  /**
   * Asks for the skills the session sees.
   *
   * @param session CLI state with the working directory
   * @return criteria
   */
  ListSkillsCriteria toListSkillsCriteria(SessionState session);

  /**
   * Builds the call of a skill.
   *
   * @param session CLI state with the working directory
   * @param name skill name
   * @param arguments the rest of the input, files already attached
   * @return criteria
   */
  @Mapping(target = "workingDirectory", source = "session.workingDirectory")
  @Mapping(target = "name", source = "name")
  @Mapping(target = "arguments", source = "arguments")
  ExpandSkillCriteria toExpandSkillCriteria(SessionState session, String name, String arguments);

  /**
   * Builds the command that switches the memory of the session.
   *
   * @param session CLI state with the session
   * @param enabled new value
   * @return toggle command
   */
  @Mapping(target = "sessionId", source = "session.sessionId")
  @Mapping(target = "enabled", source = "enabled")
  ToggleMemoryCommand toToggleMemoryCommand(SessionState session, boolean enabled);

  /**
   * Builds the command that saves a fact.
   *
   * @param session CLI state with the working directory
   * @param scope who sees the fact
   * @param text the fact
   * @return add command
   */
  @Mapping(target = "workingDirectory", source = "session.workingDirectory")
  @Mapping(target = "scope", source = "scope")
  @Mapping(target = "text", source = "text")
  @Mapping(target = "agent", ignore = true)
  AddMemoryCommand toAddMemoryCommand(SessionState session, MemoryScope scope, String text);

  /**
   * Builds the command that removes a memory entry.
   *
   * @param reference full or short id
   * @return delete command
   */
  @Mapping(target = "reference", source = "reference")
  DeleteMemoryCommand toDeleteMemoryCommand(String reference);

  /**
   * Builds the command that exports the memory of the session.
   *
   * @param session CLI state with the working directory
   * @param path target file, empty for a generated name
   * @return export command
   */
  @Mapping(target = "workingDirectory", source = "session.workingDirectory")
  @Mapping(target = "baseDirectory", source = "session.workingDirectory")
  @Mapping(target = "path", source = "path")
  ExportMemoryCommand toExportMemoryCommand(SessionState session, String path);

  /**
   * Builds the command that cancels the running turn.
   *
   * @param session CLI state
   * @return cancel command
   */
  CancelTurnCommand toCancelTurnCommand(SessionState session);

  /**
   * Builds the command that starts a new session.
   *
   * @param session CLI state
   * @return start command
   */
  StartSessionCommand toStartSessionCommand(SessionState session);

  /**
   * Builds the command that continues a stored session.
   *
   * @param session CLI state with the working directory
   * @param reference session identifier or prefix; empty for the latest session
   * @return resume command
   */
  @Mapping(target = "workingDirectory", source = "session.workingDirectory")
  @Mapping(target = "reference", source = "reference")
  ResumeSessionCommand toResumeSessionCommand(SessionState session, String reference);

  /**
   * Builds the command that compacts the current session.
   *
   * @param session CLI state with session, provider and model
   * @return compact command
   */
  CompactSessionCommand toCompactSessionCommand(SessionState session);

  /**
   * Builds the command that saves the latest answer; no turn is running, so none is skipped.
   *
   * @param session CLI state with session and working directory
   * @param path target file, empty for a generated name
   * @return save command
   */
  @Mapping(target = "sessionId", source = "session.sessionId")
  @Mapping(target = "workingDirectory", source = "session.workingDirectory")
  @Mapping(target = "path", source = "path")
  @Mapping(target = "skipCurrentTurn", constant = "false")
  SaveAnswerCommand toSaveAnswerCommand(SessionState session, String path);

  /**
   * Builds the command that exports the current session to a file.
   *
   * @param session CLI state with the session
   * @param path target file, empty for a generated name
   * @param includeThinking whether to include the stored reasoning
   * @param includeTools whether to include the tool calls
   * @param includeMemory whether to add the memory the session sees
   * @param includeAgents whether to add the work of the agents
   * @return export command
   */
  @Mapping(target = "sessionId", source = "session.sessionId")
  @Mapping(target = "path", source = "path")
  @Mapping(target = "includeThinking", source = "includeThinking")
  @Mapping(target = "includeTools", source = "includeTools")
  @Mapping(target = "includeMemory", source = "includeMemory")
  @Mapping(target = "includeAgents", source = "includeAgents")
  ExportSessionCommand toExportSessionCommand(SessionState session, String path,
      boolean includeThinking, boolean includeTools, boolean includeMemory,
      boolean includeAgents);

  /**
   * Builds the command that switches the model within the provider of the session.
   *
   * @param session CLI state with the current provider
   * @param model requested model tag
   * @return switch command
   */
  @Mapping(target = "provider", source = "session.provider")
  @Mapping(target = "model", source = "model")
  SwitchModelCommand toSwitchModelCommand(SessionState session, String model);

  /**
   * Builds the command that unloads a model.
   *
   * @param target model tag or process identifier
   * @return stop command
   */
  @Mapping(target = "target", source = "target")
  StopModelCommand toStopModelCommand(String target);

  /**
   * Builds the command that switches to another provider.
   *
   * @param provider target provider
   * @return switch command
   */
  @Mapping(target = "provider", source = "provider")
  SwitchProviderCommand toSwitchProviderCommand(ProviderId provider);

  /**
   * Builds the provider list criteria marking the provider of the session.
   *
   * @param session CLI state with the current provider
   * @return list criteria
   */
  @Mapping(target = "activeProvider", source = "provider")
  ListProvidersCriteria toListProvidersCriteria(SessionState session);

  /**
   * Builds the command that toggles thinking for the current model.
   *
   * @param session CLI state with the current provider and model
   * @param enabled requested thinking state
   * @return toggle command
   */
  @Mapping(target = "provider", source = "session.provider")
  @Mapping(target = "model", source = "session.model")
  @Mapping(target = "enabled", source = "enabled")
  ToggleThinkingCommand toToggleThinkingCommand(SessionState session, boolean enabled);

  /**
   * Builds the model list criteria.
   *
   * @param provider provider whose models are listed
   * @param namePrefix name prefix, empty for all models
   * @return list criteria
   */
  @Mapping(target = "provider", source = "provider")
  @Mapping(target = "namePrefix", source = "namePrefix")
  ListModelsCriteria toListModelsCriteria(ProviderId provider, String namePrefix);

  /**
   * Builds the loaded model list criteria.
   *
   * @param namePrefix name prefix, empty for all loaded models
   * @return list criteria
   */
  @Mapping(target = "namePrefix", source = "namePrefix")
  ListRunningModelsCriteria toListRunningModelsCriteria(String namePrefix);

  /**
   * Builds the session list criteria for the working directory.
   *
   * @param session CLI state with the working directory
   * @return list criteria
   */
  ListSessionsCriteria toListSessionsCriteria(SessionState session);

  /**
   * Builds the command that deletes the stored sessions of the working directory.
   *
   * @param session CLI state with the working directory and the session to keep
   * @return purge command
   */
  @Mapping(target = "currentSessionId", source = "sessionId")
  PurgeSessionsCommand toPurgeSessionsCommand(SessionState session);

  /**
   * Builds the context usage criteria for the current session and model.
   *
   * @param session CLI state
   * @return usage criteria
   */
  ContextUsageCriteria toContextUsageCriteria(SessionState session);

  /**
   * Builds the status line of the session.
   *
   * @param session CLI state with the mode and the model
   * @param contextPercent used share of the context, {@code null} while it is not known
   * @return the line
   */
  @Mapping(target = "mode", expression = "java(session.getMode().label())")
  @Mapping(target = "model", source = "session.model")
  @Mapping(target = "contextPercent", source = "contextPercent")
  StatusLine toStatusLine(SessionState session, @Nullable Integer contextPercent);

  /**
   * Builds the query of the rules files of the working directory.
   *
   * @param session CLI state with the working directory
   * @return criteria
   */
  ListInstructionsCriteria toListInstructionsCriteria(SessionState session);

  /**
   * Builds the tool list criteria.
   *
   * @param namePrefix name prefix, empty for all tools
   * @return list criteria
   */
  @Mapping(target = "namePrefix", source = "namePrefix")
  ListToolsCriteria toListToolsCriteria(String namePrefix);
}
