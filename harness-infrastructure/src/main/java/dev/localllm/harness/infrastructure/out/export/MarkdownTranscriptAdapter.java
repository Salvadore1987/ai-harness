package dev.localllm.harness.infrastructure.out.export;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.model.SessionTranscript;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.TranscriptEntry;
import dev.localllm.harness.application.port.out.TranscriptRendererPort;

/**
 * Renders a session transcript as a Markdown document: a header with the session metadata, then
 * the conversation under {@code ## Пользователь} and {@code ## Ассистент} headings.
 *
 * <p>Reasoning goes into a collapsed {@code <details>} block before the answer. Tool calls are a
 * list under the remark that requested them, {@code name(arguments)} with a one-line summary of
 * the result. The work of an agent, when the transcript has it, is a collapsed block under its
 * call. A compaction is a note with its summary collapsed.
 */
@Component
public class MarkdownTranscriptAdapter implements TranscriptRendererPort {

  private static final String TIME_PATTERN = "yyyy-MM-dd HH:mm";
  private static final int MAX_ARGUMENTS_LENGTH = 100;
  private static final int MAX_RESULT_LENGTH = 80;
  private static final String ELLIPSIS = "…";

  private final JsonMapper jsonMapper = JsonMapper.builder().build();
  private final DateTimeFormatter timeFormat;

  /**
   * Creates the adapter writing times in the zone of the machine.
   */
  @Autowired
  public MarkdownTranscriptAdapter() {
    this(ZoneId.systemDefault());
  }

  MarkdownTranscriptAdapter(ZoneId zone) {
    this.timeFormat = DateTimeFormatter.ofPattern(TIME_PATTERN, Locale.ROOT).withZone(zone);
  }

  @Override
  public String render(SessionTranscript transcript) {
    Map<String, String> results = toolResults(transcript.entries());
    List<String> blocks = new ArrayList<>();
    blocks.add("# " + title(transcript.session()));
    blocks.add(metadata(transcript));
    boolean inAnswer = false;
    for (TranscriptEntry entry : transcript.entries()) {
      switch (entry) {
        case TranscriptEntry.Message message when message.message().role() == Role.USER -> {
          blocks.add("## Пользователь");
          blocks.add(message.message().content().strip());
          inAnswer = false;
        }
        case TranscriptEntry.Message message when message.message().role() == Role.ASSISTANT -> {
          inAnswer = openAnswer(blocks, inAnswer);
          assistant(blocks, message.message(), results, transcript.agents());
        }
        case TranscriptEntry.Message ignored -> {
          // tool results are shown next to their calls, system messages are not exported
        }
        case TranscriptEntry.Thinking thinking -> {
          inAnswer = openAnswer(blocks, inAnswer);
          blocks.add(collapsed("Размышления", thinking.content()));
        }
        case TranscriptEntry.Compaction compaction -> {
          blocks.add(compaction(compaction.summary()));
          inAnswer = false;
        }
      }
    }
    if (!transcript.memory().isEmpty()) {
      blocks.add("## Память");
      blocks.add(String.join("\n", transcript.memory().stream().map(this::memory).toList()));
    }
    return String.join("\n\n", blocks) + "\n";
  }

  private String memory(MemoryEntry entry) {
    String scope = entry.scope() == MemoryScope.GLOBAL ? "общая" : "проекта";
    return "- " + entry.text().strip().replace("\n", "\n  ") + " _(" + scope + ", "
        + entry.id().shortId() + ")_";
  }

  private static Map<String, String> toolResults(List<TranscriptEntry> entries) {
    Map<String, String> results = new HashMap<>();
    for (TranscriptEntry entry : entries) {
      if (entry instanceof TranscriptEntry.Message message
          && message.message().role() == Role.TOOL_RESULT
          && message.message().toolCallId() != null) {
        results.put(message.message().toolCallId(), message.message().content());
      }
    }
    return results;
  }

  private static String title(SessionInfo session) {
    String title = session.title().replaceAll("\\s+", " ").strip();
    return title.isEmpty() ? "Сессия " + session.sessionId() : title;
  }

  private String metadata(SessionTranscript transcript) {
    SessionInfo session = transcript.session();
    return String.join("\n",
        "| | |",
        "|---|---|",
        row("Провайдер", session.provider().value()),
        row("Модель", code(session.model())),
        row("Папка", code(session.workingDirectory().toString())),
        row("Начата", timeFormat.format(session.createdAt())),
        row("Экспорт", timeFormat.format(transcript.exportedAt())));
  }

  private static String row(String name, String value) {
    return "| " + name + " | " + value.replace("|", "\\|") + " |";
  }

  private static boolean openAnswer(List<String> blocks, boolean inAnswer) {
    if (!inAnswer) {
      blocks.add("## Ассистент");
    }
    return true;
  }

  private void assistant(List<String> blocks, ChatMessage message, Map<String, String> results,
      Map<String, List<TranscriptEntry>> agents) {
    if (!message.content().isBlank()) {
      blocks.add(message.content().strip());
    }
    List<String> calls = new ArrayList<>();
    for (ToolCall call : message.toolCalls()) {
      calls.add("- " + code(call(call)) + " → " + result(results.get(call.id())));
      List<TranscriptEntry> work = agents.getOrDefault(call.id(), List.of());
      if (!work.isEmpty()) {
        blocks.add(String.join("\n", calls));
        calls.clear();
        // The ids come from models: an agent may repeat the id of the call that started it.
        Map<String, List<TranscriptEntry>> others = new HashMap<>(agents);
        others.remove(call.id());
        blocks.add(collapsed("Работа агента", work(work, others)));
      }
    }
    if (!calls.isEmpty()) {
      blocks.add(String.join("\n", calls));
    }
  }

  /** What an agent did, without headings: they would end up in the outline of the session. */
  private String work(List<TranscriptEntry> entries, Map<String, List<TranscriptEntry>> agents) {
    Map<String, String> results = toolResults(entries);
    List<String> blocks = new ArrayList<>();
    for (TranscriptEntry entry : entries) {
      switch (entry) {
        case TranscriptEntry.Message message when message.message().role() == Role.USER ->
            blocks.add("**Задача:** " + message.message().content().strip());
        case TranscriptEntry.Message message when message.message().role() == Role.ASSISTANT ->
            assistant(blocks, message.message(), results, agents);
        case TranscriptEntry.Message ignored -> {
          // tool results are shown next to their calls
        }
        case TranscriptEntry.Thinking thinking ->
            blocks.add(collapsed("Размышления", thinking.content()));
        case TranscriptEntry.Compaction compaction ->
            blocks.add(compaction(compaction.summary()));
      }
    }
    return String.join("\n\n", blocks);
  }

  private static String compaction(String summary) {
    String note = "> **История сжата.** Дальше модель видела сводку вместо сообщений выше.";
    return summary.isBlank() ? note : note + "\n\n" + collapsed("Сводка", summary);
  }

  private static String collapsed(String label, String text) {
    return "<details>\n<summary>" + label + "</summary>\n\n" + text.strip() + "\n\n</details>";
  }

  private String call(ToolCall call) {
    return call.name() + "(" + shorten(arguments(call.argumentsJson()), MAX_ARGUMENTS_LENGTH)
        + ")";
  }

  private String arguments(String argumentsJson) {
    JsonNode node;
    try {
      node = jsonMapper.readTree(argumentsJson);
    } catch (JacksonException e) {
      return argumentsJson;
    }
    if (!node.isObject()) {
      return argumentsJson;
    }
    return node.properties().stream()
        .map(Map.Entry::getValue)
        .filter(value -> !value.isNull())
        .map(value -> value.isString() ? value.asString() : value.toString())
        .map(value -> value.replaceAll("\\s+", " "))
        .collect(Collectors.joining(", "));
  }

  private static String result(@Nullable String output) {
    if (output == null) {
      return "нет результата";
    }
    String text = output.strip();
    if (text.isEmpty()) {
      return "пустой вывод";
    }
    List<String> lines = text.lines().toList();
    if (lines.size() == 1) {
      return code(shorten(lines.getFirst(), MAX_RESULT_LENGTH));
    }
    return lines.size() + " " + lines(lines.size());
  }

  private static String lines(int count) {
    int lastTwo = count % 100;
    int last = count % 10;
    if (lastTwo >= 11 && lastTwo <= 14) {
      return "строк";
    }
    if (last == 1) {
      return "строка";
    }
    return last >= 2 && last <= 4 ? "строки" : "строк";
  }

  private static String code(String text) {
    return text.contains("`") ? "`` " + text + " ``" : "`" + text + "`";
  }

  private static String shorten(String text, int maxLength) {
    return text.length() <= maxLength ? text : text.substring(0, maxLength - 1) + ELLIPSIS;
  }
}
