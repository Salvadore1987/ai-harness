package dev.localllm.harness.application.mapper;

import java.util.List;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.result.AgentResult;
import dev.localllm.harness.application.dto.result.AgentSummaryResult;
import dev.localllm.harness.application.dto.result.SavedAgentResult;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentDescriptor;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.AgentProblem;
import dev.localllm.harness.application.model.AgentProfile;
import dev.localllm.harness.application.model.StoredAgent;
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
