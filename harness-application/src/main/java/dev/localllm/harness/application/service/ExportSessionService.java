package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.command.ExportSessionCommand;
import dev.localllm.harness.application.dto.result.ExportedSessionResult;
import dev.localllm.harness.application.exception.NothingToExportException;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.model.SessionTranscript;
import dev.localllm.harness.application.model.TranscriptEntry;
import dev.localllm.harness.application.port.in.ExportSessionUseCase;
import dev.localllm.harness.application.port.out.AnswerFilePort;
import dev.localllm.harness.application.port.out.SessionCatalogPort;
import dev.localllm.harness.application.port.out.SessionTranscriptPort;
import dev.localllm.harness.application.port.out.TranscriptRendererPort;

/**
 * Exports a whole stored session, including the messages a compaction replaced.
 *
 * <p>System messages are never exported. Reasoning is kept only on request; without tool calls
 * the tool results are dropped too, and so are assistant messages that only called tools. A
 * relative file is resolved against the directory of the session. Without a file name, or with a
 * directory, the file is named {@code session-<date>-<time>.md} in local time.
 */
public class ExportSessionService implements ExportSessionUseCase {

  private static final DateTimeFormatter FILE_TIMESTAMP =
      DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT).withZone(ZoneId.systemDefault());

  private final SessionCatalogPort sessionCatalogPort;
  private final SessionTranscriptPort sessionTranscriptPort;
  private final TranscriptRendererPort transcriptRendererPort;
  private final AnswerFilePort answerFilePort;
  private final Clock clock;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param sessionCatalogPort session metadata
   * @param sessionTranscriptPort everything stored about the session
   * @param transcriptRendererPort turns the transcript into Markdown
   * @param answerFilePort writes the file
   * @param clock source of the export time and the generated file name
   * @param mapper converts the outcome into the result
   */
  public ExportSessionService(
      SessionCatalogPort sessionCatalogPort,
      SessionTranscriptPort sessionTranscriptPort,
      TranscriptRendererPort transcriptRendererPort,
      AnswerFilePort answerFilePort,
      Clock clock,
      TurnApplicationMapper mapper) {
    this.sessionCatalogPort = sessionCatalogPort;
    this.sessionTranscriptPort = sessionTranscriptPort;
    this.transcriptRendererPort = transcriptRendererPort;
    this.answerFilePort = answerFilePort;
    this.clock = clock;
    this.mapper = mapper;
  }

  @Override
  public ExportedSessionResult execute(ExportSessionCommand command) {
    SessionInfo session = sessionCatalogPort.find(command.sessionId())
        .orElseThrow(() -> new NothingToExportException(command.sessionId().toString()));
    List<TranscriptEntry> entries =
        select(sessionTranscriptPort.read(command.sessionId()), command);
    if (entries.stream().noneMatch(TranscriptEntry.Message.class::isInstance)) {
      throw new NothingToExportException(command.sessionId().toString());
    }
    String markdown = transcriptRendererPort.render(
        new SessionTranscript(session, entries, clock.instant()));
    Path file = target(session.workingDirectory(), command.path());
    if (file != null) {
      answerFilePort.write(file, markdown);
    }
    return mapper.toExportedSessionResult(markdown, file);
  }

  private static List<TranscriptEntry> select(
      List<TranscriptEntry> stored, ExportSessionCommand command) {
    List<TranscriptEntry> selected = new ArrayList<>(stored.size());
    for (TranscriptEntry entry : stored) {
      Optional<TranscriptEntry> kept = switch (entry) {
        case TranscriptEntry.Message message -> message(message.message(), command.includeTools());
        case TranscriptEntry.Thinking thinking ->
            command.includeThinking() ? Optional.of(thinking) : Optional.empty();
        case TranscriptEntry.Compaction compaction -> Optional.of(compaction);
      };
      kept.ifPresent(selected::add);
    }
    return selected;
  }

  private static Optional<TranscriptEntry> message(ChatMessage message, boolean includeTools) {
    return switch (message.role()) {
      case SYSTEM -> Optional.empty();
      case USER -> Optional.of(new TranscriptEntry.Message(message));
      case TOOL_RESULT ->
          includeTools ? Optional.of(new TranscriptEntry.Message(message)) : Optional.empty();
      case ASSISTANT -> assistant(message, includeTools);
    };
  }

  private static Optional<TranscriptEntry> assistant(ChatMessage message, boolean includeTools) {
    if (includeTools || message.toolCalls().isEmpty()) {
      return Optional.of(new TranscriptEntry.Message(message));
    }
    if (message.content().isBlank()) {
      return Optional.empty();
    }
    return Optional.of(new TranscriptEntry.Message(
        new ChatMessage(Role.ASSISTANT, message.content())));
  }

  private @Nullable Path target(Path workingDirectory, @Nullable String path) {
    if (path == null) {
      return null;
    }
    Path requested = workingDirectory.resolve(path.strip()).toAbsolutePath().normalize();
    if (path.isBlank() || answerFilePort.isDirectory(requested)) {
      return requested.resolve("session-" + FILE_TIMESTAMP.format(clock.instant()) + ".md");
    }
    return requested;
  }
}
