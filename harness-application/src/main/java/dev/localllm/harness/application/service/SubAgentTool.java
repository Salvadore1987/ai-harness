package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentDescriptor;
import dev.localllm.harness.application.model.AgentProblem;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.port.in.RunSubAgentUseCase;

/**
 * Describes the tool {@code agent_run} with the agents a session can use.
 */
public class SubAgentTool {

  private static final String DESCRIPTION = """
      Runs an agent on a task and returns its final answer. The agent works in a session of its \
      own and does not see this conversation: put everything it needs to know into the task. \
      Call it when the user names an agent, or when the task fits the description of one. \
      Agents:
      """;

  private final AgentCatalog agentCatalog;
  private final AgentValidator agentValidator;

  /**
   * Creates the tool.
   *
   * @param agentCatalog agents of a session
   * @param agentValidator tells which of them can be used
   */
  public SubAgentTool(AgentCatalog agentCatalog, AgentValidator agentValidator) {
    this.agentCatalog = agentCatalog;
    this.agentValidator = agentValidator;
  }

  /**
   * Lists the agents the session can use: not overridden and without blocking mistakes.
   *
   * @param workingDirectory directory of the session
   * @return the agents by name
   */
  public List<AgentDefinition> usable(Path workingDirectory) {
    return agentCatalog.visible(workingDirectory).stream()
        .filter(agent -> !agent.overridden())
        .map(AgentDescriptor::agent)
        .map(StoredAgent::definition)
        .filter(Objects::nonNull)
        .filter(agent -> agentValidator.validate(agent, workingDirectory).stream()
            .noneMatch(AgentProblem::blocking))
        .toList();
  }

  /**
   * Describes the tool for the model.
   *
   * @param workingDirectory directory of the session
   * @return the tool; empty if the session has no agent to run
   */
  public Optional<ToolSpec> spec(Path workingDirectory) {
    List<AgentDefinition> agents = usable(workingDirectory);
    if (agents.isEmpty()) {
      return Optional.empty();
    }
    String list = agents.stream()
        .map(agent -> "- " + agent.name() + ": " + agent.description())
        .collect(Collectors.joining("\n"));
    // The names of the agents are ids, so they need no escaping.
    String names = agents.stream().map(agent -> '"' + agent.name() + '"')
        .collect(Collectors.joining(","));
    return Optional.of(new ToolSpec(RunSubAgentUseCase.TOOL_NAME, DESCRIPTION + list,
        "{\"type\":\"object\",\"properties\":{\"agent\":{\"type\":\"string\",\"enum\":[" + names
            + "]},\"task\":{\"type\":\"string\",\"description\":\"Complete task for the agent\"}},"
            + "\"required\":[\"agent\",\"task\"],\"additionalProperties\":false}",
        ToolSource.BUILTIN, null));
  }
}
