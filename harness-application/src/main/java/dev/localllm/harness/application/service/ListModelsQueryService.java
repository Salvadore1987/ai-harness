package dev.localllm.harness.application.service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import dev.localllm.harness.application.dto.query.ListModelsCriteria;
import dev.localllm.harness.application.dto.result.ModelSummaryResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.model.RunningModelInfo;
import dev.localllm.harness.application.port.in.ListModelsQuery;
import dev.localllm.harness.application.port.out.ModelCatalogPort;
import dev.localllm.harness.application.port.out.RunningModelsPort;

/**
 * Lists the installed models matching a name prefix, sorted by name, with the process of each
 * loaded one.
 */
public class ListModelsQueryService implements ListModelsQuery {

  private final ModelCatalogPort modelCatalogPort;
  private final RunningModelsPort runningModelsPort;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param modelCatalogPort installed models
   * @param runningModelsPort loaded models and their processes
   * @param mapper converts model metadata into summaries
   */
  public ListModelsQueryService(ModelCatalogPort modelCatalogPort,
      RunningModelsPort runningModelsPort, TurnApplicationMapper mapper) {
    this.modelCatalogPort = modelCatalogPort;
    this.runningModelsPort = runningModelsPort;
    this.mapper = mapper;
  }

  @Override
  public List<ModelSummaryResult> execute(ListModelsCriteria criteria) {
    Map<String, Long> pids = pidsByModel(criteria.provider());
    return modelCatalogPort.listModels(criteria.provider()).stream()
        .filter(model -> model.name().startsWith(criteria.namePrefix()))
        .sorted(Comparator.comparing(ModelInfo::name))
        .map(model -> mapper.toModelSummary(model, pids.get(model.name())))
        .toList();
  }

  /** Only Ollama runs its models in local processes. */
  private Map<String, Long> pidsByModel(ProviderId provider) {
    if (!ProviderId.OLLAMA.equals(provider)) {
      return Map.of();
    }
    return runningModelsPort.listRunning().stream()
        .filter(model -> model.pid() != null)
        .collect(Collectors.toMap(
            RunningModelInfo::name, RunningModelInfo::pid, (first, second) -> first));
  }
}
