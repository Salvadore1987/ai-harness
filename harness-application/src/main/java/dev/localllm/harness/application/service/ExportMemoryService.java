package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.command.ExportMemoryCommand;
import dev.localllm.harness.application.dto.result.ExportedMemoryResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.MemoryDocument;
import dev.localllm.harness.application.port.in.ExportMemoryUseCase;
import dev.localllm.harness.application.port.out.AnswerFilePort;
import dev.localllm.harness.application.port.out.MemoryRendererPort;

/**
 * Exports the memory of a session, or the whole memory, to Markdown. Empty memory is exported
 * too: the document says there are no entries.
 */
public class ExportMemoryService implements ExportMemoryUseCase {

  private final MemoryCatalog memoryCatalog;
  private final MemoryRendererPort memoryRendererPort;
  private final AnswerFilePort answerFilePort;
  private final Clock clock;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param memoryCatalog selects the entries
   * @param memoryRendererPort formats the document
   * @param answerFilePort writes the file
   * @param clock time of the export
   * @param mapper builds the result
   */
  public ExportMemoryService(MemoryCatalog memoryCatalog, MemoryRendererPort memoryRendererPort,
      AnswerFilePort answerFilePort, Clock clock, TurnApplicationMapper mapper) {
    this.memoryCatalog = memoryCatalog;
    this.memoryRendererPort = memoryRendererPort;
    this.answerFilePort = answerFilePort;
    this.clock = clock;
    this.mapper = mapper;
  }

  @Override
  public ExportedMemoryResult execute(ExportMemoryCommand command) {
    Path workingDirectory = command.workingDirectory();
    @Nullable Path project = workingDirectory == null
        ? null : memoryCatalog.project(workingDirectory).orElse(null);
    Instant now = clock.instant();
    String markdown = memoryRendererPort.render(
        new MemoryDocument(memoryCatalog.withAgents(workingDirectory), project, now));
    Path file = ExportFiles.target(answerFilePort, command.baseDirectory(), command.path(),
        "memory", now);
    if (file != null) {
      answerFilePort.write(file, markdown);
    }
    return mapper.toExportedMemoryResult(markdown, file);
  }
}
