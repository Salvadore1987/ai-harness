package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.command.AddMemoryCommand;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;
import dev.localllm.harness.application.exception.MemoryRequiresProjectException;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.port.in.AddMemoryUseCase;
import dev.localllm.harness.application.port.out.MemoryPort;

/**
 * Saves a fact to the long-term memory.
 */
public class AddMemoryService implements AddMemoryUseCase {

  private final MemoryCatalog memoryCatalog;
  private final MemoryPort memoryPort;
  private final Clock clock;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param memoryCatalog checks the text and finds the project
   * @param memoryPort stores the entry
   * @param clock time of saving
   * @param mapper builds the result
   */
  public AddMemoryService(MemoryCatalog memoryCatalog, MemoryPort memoryPort, Clock clock,
      TurnApplicationMapper mapper) {
    this.memoryCatalog = memoryCatalog;
    this.memoryPort = memoryPort;
    this.clock = clock;
    this.mapper = mapper;
  }

  @Override
  public MemoryEntryResult execute(AddMemoryCommand command) {
    String text = memoryCatalog.text(command.text());
    @Nullable Path project = null;
    if (command.scope() == MemoryScope.PROJECT) {
      project = memoryCatalog.project(command.workingDirectory())
          .orElseThrow(() -> new MemoryRequiresProjectException(
              command.workingDirectory().toString()));
    }
    Instant now = clock.instant();
    MemoryEntry entry =
        new MemoryEntry(MemoryId.newId(), command.scope(), project, text, now, now);
    memoryPort.save(entry);
    return mapper.toMemoryEntryResult(entry);
  }
}
