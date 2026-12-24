package dev.localllm.harness.application.mapper;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.command.RunSubAgentCommand;
import dev.localllm.harness.application.dto.command.ToggleAgentAutostartCommand;
import dev.localllm.harness.application.dto.result.AgentAutostartResult;
import dev.localllm.harness.application.dto.result.AgentImportResult;
import dev.localllm.harness.application.dto.result.AgentResult;
import dev.localllm.harness.application.dto.result.AgentSummaryResult;
import dev.localllm.harness.application.dto.result.AgentsDocumentResult;
import dev.localllm.harness.application.dto.result.ExportedAgentResult;
import dev.localllm.harness.application.dto.result.SavedAgentResult;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentDescriptor;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.AgentProblem;
import dev.localllm.harness.application.model.AgentProfile;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.ToolTurn;
import dev.localllm.harness.application.model.WorkflowNode;

/**
 * Converts agent files into use case results.
 */
@Mapper(imports = List.class)
public interface AgentApplicationMapper {

  /**
   * Describes an agent in a list.
   *
   * @param descriptor the agent as the session sees it
   * @param problems number of broken rules
   * @return the result
   */
  @Mapping(target = "name", source = "descriptor.agent.name")
  @Mapping(target = "description", source = "descriptor.agent.definition.description")
  @Mapping(target = "scope", source = "descriptor.agent.scope")
  @Mapping(target = "file", source = "descriptor.agent.file")
  @Mapping(target = "error", source = "descriptor.agent.error")
  AgentSummaryResult toSummaryResult(AgentDescriptor descriptor, int problems);

  /**
   * Describes an agent file.
   *
   * @param agent the agent file
   * @param workflows names of the workflows that use it
   * @param problems broken rules and warnings
   * @return the result
   */
  AgentResult toAgentResult(StoredAgent agent, List<String> workflows,
      List<AgentProblem> problems);

  /**
   * Describes a written file.
   *
   * @param revision its new revision
   * @param problems broken rules and warnings
   * @return the result
   */
  SavedAgentResult toSavedResult(String revision, List<AgentProblem> problems);

  /**
   * Changes where the model of an agent comes from.
   *
   * @param agent the agent
   * @param provider its provider, empty for none
   * @param model its model
   * @param extra its extra fields
   * @return the changed agent
   */
  @Mapping(target = "provider", source = "provider")
  @Mapping(target = "model", source = "model")
  @Mapping(target = "extra", source = "extra")
  AgentDefinition withModel(AgentDefinition agent, String provider, String model,
      Map<String, @Nullable Object> extra);

  /**
   * Describes an exported agent.
   *
   * @param markdown the agent file
   * @param file the written file, {@code null} for none
   * @param foreignModel whether Claude Code does not know its model
   * @return the result
   */
  @Mapping(target = "file", source = "file")
  ExportedAgentResult toExportedResult(String markdown, @Nullable Path file,
      boolean foreignModel);

  /**
   * Describes the document about the agents.
   *
   * @param markdown the document
   * @param file the written file, {@code null} for none
   * @return the result
   */
  @Mapping(target = "file", source = "file")
  AgentsDocumentResult toDocumentResult(String markdown, @Nullable Path file);

  /**
   * Describes an agent to import.
   *
   * @param definition the agent
   * @param problems broken rules and warnings
   * @param taken agents of the same name
   * @return the result
   */
  @Mapping(target = "definition", source = "definition")
  AgentImportResult toImportResult(AgentDefinition definition, List<AgentProblem> problems,
      List<StoredAgent> taken);

  /**
   * Builds the turn of a called agent: without the switches of the chat, in the mode
   * of the caller or the stricter one of the agent. The consent to the agent covers those it calls.
   *
   * @param command the call
   * @param sessionId session of the agent
   * @param profile its profile
   * @param text its task
   * @return the turn
   */
  @Mapping(target = "sessionId", source = "sessionId")
  @Mapping(target = "workingDirectory", source = "command.workingDirectory")
  @Mapping(target = "provider", source = "profile.provider")
  @Mapping(target = "model", source = "profile.model")
  @Mapping(target = "text", source = "text")
  @Mapping(target = "thinkingEnabled", source = "profile.thinking")
  @Mapping(target = "memoryEnabled", constant = "false")
  @Mapping(target = "knowledgeEnabled", constant = "false")
  @Mapping(target = "userText", constant = "")
  @Mapping(target = "agentAutostart", constant = "true")
  @Mapping(target = "mode", constant = "AGENT")
  @Mapping(target = "permissionMode",
      expression = "java(command.permissionMode().stricter(profile.permissionMode()))")
  @Mapping(target = "profile", source = "profile")
  ToolTurn toToolTurn(RunSubAgentCommand command, SessionId sessionId, AgentProfile profile,
      String text);

  /**
   * Describes the autostart switch after a change.
   *
   * @param command accepted change
   * @return the switch
   */
  AgentAutostartResult toAgentAutostartResult(ToggleAgentAutostartCommand command);

  /**
   * Wraps the id of a provider.
   *
   * @param provider the id
   * @return the id as a value object
   */
  default ProviderId toProviderId(String provider) {
    return new ProviderId(provider);
  }

  /**
   * Builds the profile of a workflow node: that of its agent, or one from its own fields.
   *
   * @param node the agent node of a valid workflow
   * @param agent the agent the node names, {@code null} if it names none
   * @return the profile
   */
  default AgentProfile toProfile(WorkflowNode node, @Nullable AgentDefinition agent) {
    return agent == null ? toProfile(node) : toProfile(agent);
  }

  /**
   * Builds the profile of a node that names its model itself.
   *
   * @param node the agent node of a valid workflow
   * @return the profile, without a role and skills
   */
  @Mapping(target = "skills", expression = "java(List.of())")
  @Mapping(target = "role", ignore = true)
  @Mapping(target = "agent", ignore = true)
  @Mapping(target = "permissionMode", ignore = true)
  @Mapping(target = "memory", ignore = true)
  AgentProfile toProfile(WorkflowNode node);

  /**
   * Builds the profile of an agent, which gets all the tools.
   *
   * @param agent a valid agent
   * @return the profile
   */
  @Mapping(target = "tools", ignore = true)
  @Mapping(target = "role", source = "systemPrompt")
  @Mapping(target = "agent", source = "name")
  AgentProfile toProfile(AgentDefinition agent);

  /**
   * Converts the name of an agent file.
   *
   * @param name the name
   * @return the checked name
   */
  default AgentName toAgentName(String name) {
    return new AgentName(name);
  }
}
