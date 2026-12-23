package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import dev.localllm.harness.application.exception.HarnessException;
import dev.localllm.harness.application.exception.WorkflowNotRunnableException;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.model.AgentProfile;
import dev.localllm.harness.application.model.ModelCapability;
import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderInfo;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;
import dev.localllm.harness.application.model.WorkflowProblem;
import dev.localllm.harness.application.model.WorkflowProblem.Kind;
import dev.localllm.harness.application.port.in.SearchKnowledgeQuery;
import dev.localllm.harness.application.port.out.ModelCatalogPort;
import dev.localllm.harness.application.port.out.ProviderCatalogPort;
import dev.localllm.harness.application.port.out.ToolExecutorPort;

/**
 * Checks before a run that a workflow has no mistakes and that its providers, models and tools
 * are there, so that this does not come out after paid calls.
 */
public class WorkflowPreflight {

  private final WorkflowValidator validator;
  private final ProviderCatalogPort providerCatalogPort;
  private final ModelCatalogPort modelCatalogPort;
  private final ToolExecutorPort toolExecutorPort;
  private final KnowledgeCatalog knowledgeCatalog;
  private final AgentApplicationMapper agentMapper;

  /**
   * Creates the check.
   *
   * @param validator finds the mistakes of the graph
   * @param providerCatalogPort tells which providers can be used
   * @param modelCatalogPort tells what the models can do
   * @param toolExecutorPort all registered tools
   * @param knowledgeCatalog collections of the project
   * @param agentMapper builds the profiles of the nodes
   */
  public WorkflowPreflight(WorkflowValidator validator, ProviderCatalogPort providerCatalogPort,
      ModelCatalogPort modelCatalogPort, ToolExecutorPort toolExecutorPort,
      KnowledgeCatalog knowledgeCatalog, AgentApplicationMapper agentMapper) {
    this.validator = validator;
    this.providerCatalogPort = providerCatalogPort;
    this.modelCatalogPort = modelCatalogPort;
    this.toolExecutorPort = toolExecutorPort;
    this.knowledgeCatalog = knowledgeCatalog;
    this.agentMapper = agentMapper;
  }

  /**
   * Checks a workflow and the agents its nodes name.
   *
   * @param definition the workflow
   * @param workingDirectory directory of the run
   * @return the agents that were checked, and warnings that do not keep it from running
   * @throws WorkflowNotRunnableException if it cannot run
   */
  public Passed check(WorkflowDefinition definition, Path workingDirectory) {
    Map<String, StoredAgent> agents = validator.agents(definition, workingDirectory);
    List<WorkflowProblem> problems =
        new ArrayList<>(validator.validate(definition, agents, workingDirectory));
    if (problems.isEmpty()) {
      Set<String> tools = toolExecutorPort.available().stream().map(ToolSpec::name)
          .collect(Collectors.toSet());
      definition.nodes().forEach((id, node) -> {
        if (node.type() == WorkflowNodeType.AGENT) {
          node.tools().stream().filter(tool -> !tools.contains(tool)).forEach(
              tool -> problems.add(new WorkflowProblem(Kind.TOOL_NOT_FOUND, id, tool)));
          StoredAgent agent = node.agent() == null ? null : agents.get(node.agent());
          checkModel(id, node, agentMapper.toProfile(node,
              agent == null ? null : agent.definition()), problems);
        }
      });
    }
    if (!problems.isEmpty()) {
      throw new WorkflowNotRunnableException(definition.name(), problems);
    }
    return new Passed(agents, warnings(definition, workingDirectory));
  }

  private void checkModel(String id, WorkflowNode node, AgentProfile profile,
      List<WorkflowProblem> problems) {
    String name = profile.provider();
    ProviderId provider = new ProviderId(name);
    Optional<ProviderInfo> info = providerCatalogPort.find(provider);
    if (info.isEmpty() || !info.get().available()) {
      problems.add(new WorkflowProblem(
          info.isEmpty() ? Kind.PROVIDER_NOT_FOUND : Kind.PROVIDER_UNAVAILABLE, id, name));
      return;
    }
    String model = profile.model();
    try {
      modelCatalogPort.findModel(provider, model).ifPresentOrElse(
          found -> checkCapabilities(id, node, profile, found, problems),
          () -> problems.add(new WorkflowProblem(Kind.MODEL_NOT_FOUND, id, model)));
    } catch (HarnessException e) {
      problems.add(new WorkflowProblem(Kind.PROVIDER_UNAVAILABLE, id, e.getMessage()));
    }
  }

  private static void checkCapabilities(String id, WorkflowNode node, AgentProfile profile,
      ModelInfo model, List<WorkflowProblem> problems) {
    List<String> tools = profile.tools();
    boolean needsTools = tools == null || !tools.isEmpty() || node.outcomes().size() > 1;
    if (needsTools && !model.capabilities().contains(ModelCapability.TOOLS)) {
      problems.add(new WorkflowProblem(Kind.MODEL_WITHOUT_TOOLS, id, model.name()));
    }
    if (profile.thinking() && !model.capabilities().contains(ModelCapability.THINKING)) {
      problems.add(new WorkflowProblem(Kind.MODEL_WITHOUT_THINKING, id, model.name()));
    }
  }

  private List<WorkflowProblem> warnings(WorkflowDefinition definition, Path workingDirectory) {
    if (!knowledgeCatalog.searchable(workingDirectory).isEmpty()) {
      return List.of();
    }
    return definition.nodes().entrySet().stream()
        .filter(node -> node.getValue().tools().contains(SearchKnowledgeQuery.TOOL_NAME))
        .map(node -> new WorkflowProblem(Kind.NO_KNOWLEDGE, node.getKey(), null))
        .toList();
  }

  /**
   * What a workflow that can run was checked with.
   *
   * @param agents the agents its nodes name, by name
   * @param warnings warnings for the user
   */
  public record Passed(Map<String, StoredAgent> agents, List<WorkflowProblem> warnings) {
  }
}
