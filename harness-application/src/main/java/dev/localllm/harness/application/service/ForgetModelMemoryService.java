package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.DeleteMemoryCommand;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.MemoryChangeAction;
import dev.localllm.harness.application.port.in.ForgetModelMemoryUseCase;
import dev.localllm.harness.application.port.in.DeleteMemoryUseCase;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Removes an entry for the model through {@link DeleteMemoryUseCase} and reports it.
 */
public class ForgetModelMemoryService implements ForgetModelMemoryUseCase {

  private final DeleteMemoryUseCase deleteMemoryUseCase;
  private final TurnOutputPort turnOutputPort;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param deleteMemoryUseCase changes the memory
   * @param turnOutputPort presentation of the current turn
   * @param mapper builds the change
   */
  public ForgetModelMemoryService(DeleteMemoryUseCase deleteMemoryUseCase,
      TurnOutputPort turnOutputPort, TurnApplicationMapper mapper) {
    this.deleteMemoryUseCase = deleteMemoryUseCase;
    this.turnOutputPort = turnOutputPort;
    this.mapper = mapper;
  }

  @Override
  public MemoryEntryResult execute(DeleteMemoryCommand command) {
    MemoryEntryResult entry = deleteMemoryUseCase.execute(command);
    turnOutputPort.onMemoryChanged(
        mapper.toMemoryChangeResult(MemoryChangeAction.FORGOTTEN, entry));
    return entry;
  }
}
