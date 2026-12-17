package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.StopModelCommand;
import dev.localllm.harness.application.dto.result.StoppedModelResult;

/**
 * Stops a loaded model and frees the memory it takes.
 */
public interface StopModelUseCase {

  /**
   * Finds the loaded model by its name or process identifier and unloads it.
   *
   * @param command name or process identifier of the model
   * @return the stopped model
   * @throws dev.localllm.harness.application.exception.ModelNotRunningException if no loaded
   *     model matches
   */
  StoppedModelResult execute(StopModelCommand command);
}
