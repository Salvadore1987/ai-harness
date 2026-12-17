package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.StopModelCommand;
import dev.localllm.harness.application.dto.result.StoppedModelResult;
import dev.localllm.harness.application.exception.ModelNotRunningException;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.RunningModelInfo;
import dev.localllm.harness.application.port.in.StopModelUseCase;
import dev.localllm.harness.application.port.out.RunningModelsPort;

/**
 * Unloads a model found among the loaded ones, so an arbitrary process can never be stopped.
 */
public class StopModelService implements StopModelUseCase {

  private static final String DEFAULT_TAG = ":latest";

  private final RunningModelsPort runningModelsPort;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param runningModelsPort loaded models
   * @param mapper converts the stopped model into the result
   */
  public StopModelService(RunningModelsPort runningModelsPort, TurnApplicationMapper mapper) {
    this.runningModelsPort = runningModelsPort;
    this.mapper = mapper;
  }

  @Override
  public StoppedModelResult execute(StopModelCommand command) {
    RunningModelInfo model = runningModelsPort.listRunning().stream()
        .filter(running -> matches(running, command.target()))
        .findFirst()
        .orElseThrow(() -> new ModelNotRunningException(command.target()));
    runningModelsPort.unload(model.name());
    return mapper.toStoppedModelResult(model);
  }

  private static boolean matches(RunningModelInfo model, String target) {
    return model.name().equals(target)
        || model.name().equals(target + DEFAULT_TAG)
        || model.pid() != null && model.pid().toString().equals(target);
  }
}
