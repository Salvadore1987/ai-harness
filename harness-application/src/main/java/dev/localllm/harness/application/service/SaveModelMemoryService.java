package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.AddMemoryCommand;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.MemoryChangeAction;
import dev.localllm.harness.application.port.in.SaveModelMemoryUseCase;
import dev.localllm.harness.application.port.in.AddMemoryUseCase;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Saves an entry for the model through {@link AddMemoryUseCase} and reports it.
 */
public class SaveModelMemoryService implements SaveModelMemoryUseCase {

  private final AddMemoryUseCase addMemoryUseCase;
  private final TurnOutputPort turnOutputPort;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param addMemoryUseCase changes the memory
   * @param turnOutputPort presentation of the current turn
   * @param mapper builds the change
   */
  public SaveModelMemoryService(AddMemoryUseCase addMemoryUseCase, TurnOutputPort turnOutputPort,
      TurnApplicationMapper mapper) {
    this.addMemoryUseCase = addMemoryUseCase;
    this.turnOutputPort = turnOutputPort;
    this.mapper = mapper;
  }

  @Override
  public MemoryEntryResult execute(AddMemoryCommand command) {
    MemoryEntryResult entry = addMemoryUseCase.execute(command);
    // The chat does not see the memory of an agent; its own output shows the call.
    if (entry.agent() == null) {
      turnOutputPort.onMemoryChanged(
          mapper.toMemoryChangeResult(MemoryChangeAction.SAVED, entry));
    }
    return entry;
  }
}
