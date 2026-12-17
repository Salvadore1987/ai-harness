package dev.localllm.harness.adapter.ollama;

import java.util.List;

import org.springframework.stereotype.Component;

import dev.localllm.harness.adapter.ollama.dto.OllamaRunningModels;
import dev.localllm.harness.adapter.ollama.mapper.RunningModelOllamaMapper;
import dev.localllm.harness.adapter.ollama.process.RunnerPidResolver;
import dev.localllm.harness.adapter.ollama.process.RunnerProcess;
import dev.localllm.harness.application.model.RunningModelInfo;
import dev.localllm.harness.application.port.out.RunningModelsPort;

/**
 * Reads the models loaded by Ollama from {@code GET /api/ps}, adds their processes, and unloads
 * models.
 */
@Component
public class OllamaRunningModelsAdapter implements RunningModelsPort {

  private final OllamaPsClient psClient;
  private final RunnerPidResolver pidResolver;
  private final RunningModelOllamaMapper mapper;
  private final OllamaErrorTranslator errorTranslator;

  /**
   * Creates the adapter.
   *
   * @param psClient client of {@code /api/ps}
   * @param pidResolver finds the processes serving the models
   * @param mapper converts the answer into loaded model descriptions
   * @param errorTranslator translates client failures
   */
  public OllamaRunningModelsAdapter(
      OllamaPsClient psClient,
      RunnerPidResolver pidResolver,
      RunningModelOllamaMapper mapper,
      OllamaErrorTranslator errorTranslator) {
    this.psClient = psClient;
    this.pidResolver = pidResolver;
    this.mapper = mapper;
    this.errorTranslator = errorTranslator;
  }

  @Override
  public List<RunningModelInfo> listRunning() {
    List<OllamaRunningModels.RunningModel> models;
    try {
      models = psClient.runningModels();
    } catch (RuntimeException e) {
      throw errorTranslator.translateRestFailure(e);
    }
    if (models.isEmpty()) {
      return List.of();
    }
    List<RunnerProcess> runners = pidResolver.runners();
    return models.stream()
        .filter(model -> model.name() != null)
        .map(model -> mapper.toRunningModelInfo(
            model, pidResolver.resolve(model.name(), runners)))
        .toList();
  }

  @Override
  public void unload(String name) {
    try {
      psClient.unload(name);
    } catch (RuntimeException e) {
      throw errorTranslator.translateRestFailure(e);
    }
  }
}
