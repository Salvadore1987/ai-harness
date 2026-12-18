package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.DeleteMemoryCommand;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.port.in.DeleteMemoryUseCase;
import dev.localllm.harness.application.port.out.MemoryPort;

/**
 * Removes a memory entry.
 */
public class DeleteMemoryService implements DeleteMemoryUseCase {

  private final MemoryCatalog memoryCatalog;
  private final MemoryPort memoryPort;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param memoryCatalog finds the entry
   * @param memoryPort removes it
   * @param mapper builds the result
   */
  public DeleteMemoryService(MemoryCatalog memoryCatalog, MemoryPort memoryPort,
      TurnApplicationMapper mapper) {
    this.memoryCatalog = memoryCatalog;
    this.memoryPort = memoryPort;
    this.mapper = mapper;
  }

  @Override
  public MemoryEntryResult execute(DeleteMemoryCommand command) {
    MemoryEntry entry = memoryCatalog.resolve(command.reference());
    memoryPort.delete(entry.id());
    return mapper.toMemoryEntryResult(entry);
  }
}
