package dev.localllm.harness.application.service;

import java.time.Clock;

import dev.localllm.harness.application.dto.command.UpdateMemoryCommand;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.port.in.UpdateMemoryUseCase;
import dev.localllm.harness.application.port.out.MemoryPort;

/**
 * Changes the text of a memory entry; its scope and project stay.
 */
public class UpdateMemoryService implements UpdateMemoryUseCase {

  private final MemoryCatalog memoryCatalog;
  private final MemoryPort memoryPort;
  private final Clock clock;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param memoryCatalog finds the entry and checks the text
   * @param memoryPort stores the change
   * @param clock time of the change
   * @param mapper builds the result
   */
  public UpdateMemoryService(MemoryCatalog memoryCatalog, MemoryPort memoryPort, Clock clock,
      TurnApplicationMapper mapper) {
    this.memoryCatalog = memoryCatalog;
    this.memoryPort = memoryPort;
    this.clock = clock;
    this.mapper = mapper;
  }

  @Override
  public MemoryEntryResult execute(UpdateMemoryCommand command) {
    MemoryEntry entry = memoryCatalog.resolve(command.reference());
    MemoryEntry updated = entry.withText(memoryCatalog.text(command.text()), clock.instant());
    memoryPort.save(updated);
    return mapper.toMemoryEntryResult(updated);
  }
}
