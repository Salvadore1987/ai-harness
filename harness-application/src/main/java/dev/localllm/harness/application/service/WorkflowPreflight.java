package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import dev.localllm.harness.application.exception.HarnessException;
import dev.localllm.harness.application.exception.WorkflowNotRunnableException;
import dev.localllm.harness.application.model.ModelCapability;
import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderInfo;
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

  /**
   * Creates the check.
   *
   * @param validator finds the mistakes of the graph
   * @param providerCatalogPort tells which providers can be used
   * @param modelCatalogPort tells what the models can do
   * @param toolExecutorPort all registered tools
   * @param knowledgeCatalog collections of the project
   */
  public WorkflowPreflight(WorkflowValidator validator, ProviderCatalogPort providerCatalogPort,
      ModelCatalogPort modelCatalogPort, ToolExecutorPort toolExecutorPort,
      KnowledgeCatalog knowledgeCatalog) {
    this.validator = validator;
    this.providerCatalogPort = providerCatalogPort;
    this.modelCatalogPort = modelCatalogPort;
    this.toolExecutorPort = toolExecutorPort;
    this.knowledgeCatalog = knowledgeCatalog;
  }

  /**
   * Checks a workflow.
   *
   * @param definition the workflow
   * @param workingDirectory directory of the run
   * @return warnings that do not keep it from running
   * @throws WorkflowNotRunnableException if it cannot run
   */
  public List<WorkflowProblem> check(WorkflowDefinition definition, Path workingDirectory) {
    List<WorkflowProblem> problems = new ArrayList<>(validator.validate(definition));
    definition.nodes().forEach((id, node) -> checkForks(id, node, problems));
    if (problems.isEmpty()) {
      Set<String> tools = toolExecutorPort.available().stream().map(ToolSpec::name)
          .collect(Collectors.toSet());
      definition.nodes().forEach((id, node) -> {
        if (node.type() == WorkflowNodeType.AGENT) {
          node.tools().stream().filter(tool -> !tools.contains(tool)).forEach(
              tool -> problems.add(new WorkflowProblem(Kind.TOOL_NOT_FOUND, id, tool)));
          checkModel(id, node, problems);
        }
      });
    }
    if (!problems.isEmpty()) {
      throw new WorkflowNotRunnableException(definition.name(), problems);
    }
    return warnings(definition, workingDirectory);
  }

  private static void checkForks(String id, WorkflowNode node, List<WorkflowProblem> problems) {
    node.outcomes().forEach((outcome, targets) -> {
      if (targets.stream().distinct().count() > 1) {
        problems.add(new WorkflowProblem(Kind.FORK_NOT_SUPPORTED, id, outcome));
      }
    });
  }

  private void checkModel(String id, WorkflowNode node, List<WorkflowProblem> problems) {
    String name = Objects.requireNonNull(node.provider(), "provider");
    ProviderId provider = new ProviderId(name);
    Optional<ProviderInfo> info = providerCatalogPort.find(provider);
    if (info.isEmpty() || !info.get().available()) {
      problems.add(new WorkflowProblem(
          info.isEmpty() ? Kind.PROVIDER_NOT_FOUND : Kind.PROVIDER_UNAVAILABLE, id, name));
      return;
    }
    String model = Objects.requireNonNull(node.model(), "model");
    try {
      modelCatalogPort.findModel(provider, model).ifPresentOrElse(
          found -> checkCapabilities(id, node, found, problems),
          () -> problems.add(new WorkflowProblem(Kind.MODEL_NOT_FOUND, id, model)));
    } catch (HarnessException e) {
      problems.add(new WorkflowProblem(Kind.PROVIDER_UNAVAILABLE, id, e.getMessage()));
    }
  }

  private static void checkCapabilities(String id, WorkflowNode node, ModelInfo model,
      List<WorkflowProblem> problems) {
    boolean needsTools = !node.tools().isEmpty() || node.outcomes().size() > 1;
    if (needsTools && !model.capabilities().contains(ModelCapability.TOOLS)) {
      problems.add(new WorkflowProblem(Kind.MODEL_WITHOUT_TOOLS, id, model.name()));
    }
    if (node.thinking() && !model.capabilities().contains(ModelCapability.THINKING)) {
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
}
