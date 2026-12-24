package dev.localllm.harness.infrastructure.out.export;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.model.SessionTranscript;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.TranscriptEntry;

import static org.assertj.core.api.Assertions.assertThat;

class MarkdownTranscriptAdapterTest {

  private static final SessionId SESSION_ID =
      new SessionId(UUID.fromString("01940000-0000-7000-8000-000000000001"));
  private static final Instant STARTED = Instant.parse("2026-12-18T10:02:00Z");
  private static final Instant EXPORTED = Instant.parse("2026-12-18T11:40:00Z");

  private final MarkdownTranscriptAdapter adapter = new MarkdownTranscriptAdapter(ZoneOffset.UTC);

  @Test
  void render_SessionWithToolsThinkingAndCompaction_MatchesGoldenFile() throws IOException {
    // Arrange
    ToolCall read = new ToolCall("c1", "read_file", "{\"path\":\"build.gradle.kts\"}");
    ToolCall run = new ToolCall("c2", "run_command", "{\"command\":\"./gradlew test\"}");
    ToolCall grep = new ToolCall("c3", "grep", "{\"pattern\":\"`var`\",\"path\":null}");
    SessionTranscript transcript = transcript("Что делает\nсборка?", List.of(
        message(new ChatMessage(Role.USER, "Что делает сборка?")),
        new TranscriptEntry.Thinking("Сначала прочитаю файл сборки."),
        message(ChatMessage.assistant("Посмотрю файлы.", List.of(read, run))),
        message(new ChatMessage(Role.TOOL_RESULT, "plugins {\n  java\n}\n", List.of(), "c1",
            "read_file")),
        message(new ChatMessage(Role.TOOL_RESULT, "BUILD SUCCESSFUL", List.of(), "c2",
            "run_command")),
        message(new ChatMessage(Role.ASSISTANT,
            "Сборка подключает плагин `java`.\n\n| Задача | Итог |\n|---|---|\n| test | ok |")),
        new TranscriptEntry.Compaction("Пользователь спросил о сборке."),
        message(new ChatMessage(Role.USER, "Есть ли var?")),
        message(ChatMessage.assistant("", List.of(grep))),
        message(new ChatMessage(Role.TOOL_RESULT, "", List.of(), "c3", "grep")),
        message(new ChatMessage(Role.ASSISTANT, "Нет."))));

    // Act
    String markdown = adapter.render(transcript);

    // Assert
    assertThat(markdown).isEqualTo(golden("export/transcript.md"));
  }

  @Test
  void render_CallWithoutResultAndCompactionWithoutSummary_SaysSo() {
    // Arrange
    ToolCall list = new ToolCall("c1", "list_dir", "not json");
    SessionTranscript transcript = transcript("", List.of(
        message(new ChatMessage(Role.USER, "Покажи папку")),
        message(ChatMessage.assistant("", List.of(list))),
        new TranscriptEntry.Compaction("")));

    // Act
    String markdown = adapter.render(transcript);

    // Assert
    assertThat(markdown)
        .startsWith("# Сессия " + SESSION_ID + "\n")
        .contains("- `list_dir(not json)` → нет результата")
        .endsWith("> **История сжата.** Дальше модель видела сводку вместо сообщений выше.\n");
  }

  @Test
  void render_ManyResultLines_CountsThemInRussian() {
    // Arrange
    ToolCall read = new ToolCall("c1", "read_file", "{\"path\":\"a\"}");
    SessionTranscript transcript = transcript("t", List.of(
        message(ChatMessage.assistant("", List.of(read))),
        message(new ChatMessage(Role.TOOL_RESULT, "1\n2\n3\n4\n5\n6\n7\n8\n9\n10\n11", List.of(),
            "c1", "read_file"))));

    // Act
    String markdown = adapter.render(transcript);

    // Assert
    assertThat(markdown).contains("- `read_file(a)` → 11 строк");
  }

  @Test
  void render_WithMemory_EndsWithMemorySection() {
    // Arrange
    MemoryEntry global = new MemoryEntry(
        new MemoryId(UUID.fromString("01940000-0000-7000-8000-0000000000aa")),
        MemoryScope.GLOBAL, null, "Пишу на Java", STARTED, STARTED, null);
    MemoryEntry project = new MemoryEntry(
        new MemoryId(UUID.fromString("01940000-0000-7000-8000-0000000000bb")),
        MemoryScope.PROJECT, Path.of("/work/app"), "Сборка:\n./gradlew build", STARTED, STARTED,
            null);
    SessionTranscript base = transcript("Вопрос", List.of(
        message(new ChatMessage(Role.USER, "Вопрос")),
        message(new ChatMessage(Role.ASSISTANT, "Ответ"))));
    SessionTranscript transcript = new SessionTranscript(
        base.session(), base.entries(), EXPORTED, List.of(global, project), Map.of());

    // Act
    String markdown = adapter.render(transcript);

    // Assert
    assertThat(markdown).endsWith("""
        Ответ

        ## Память

        - Пишу на Java _(общая, 000000aa)_
        - Сборка:
          ./gradlew build _(проекта, 000000bb)_
        """);
  }

  @Test
  void render_WithAgents_PutsTheirWorkUnderTheCallAndEndsOnARepeatedCallId() {
    // Arrange
    ToolCall read = new ToolCall("c1", "read_file", "{\"path\":\"a\"}");
    ToolCall agent = new ToolCall("a1", "agent_run", "{\"agent\":\"reviewer\"}");
    ToolCall again = new ToolCall("a1", "agent_run", "{\"agent\":\"writer\"}");
    SessionTranscript base = transcript("t", List.of(
        message(ChatMessage.assistant("", List.of(agent, read))),
        message(new ChatMessage(Role.TOOL_RESULT, "Done", List.of(), "a1", "agent_run"))));
    SessionTranscript transcript = new SessionTranscript(base.session(), base.entries(),
        EXPORTED, List.of(), Map.of("a1", List.of(
            message(new ChatMessage(Role.USER, "Check a")),
            new TranscriptEntry.Thinking("hm"),
            message(ChatMessage.assistant("Reading", List.of(again))),
            message(new ChatMessage(Role.ASSISTANT, "Done")))));

    // Act
    String markdown = adapter.render(transcript);

    // Assert
    assertThat(markdown).endsWith("""
        ## Ассистент

        - `agent_run(reviewer)` → `Done`

        <details>
        <summary>Работа агента</summary>

        **Задача:** Check a

        <details>
        <summary>Размышления</summary>

        hm

        </details>

        Reading

        - `agent_run(writer)` → нет результата

        Done

        </details>

        - `read_file(a)` → нет результата
        """);
  }

  private static TranscriptEntry message(ChatMessage message) {
    return new TranscriptEntry.Message(message);
  }

  private static SessionTranscript transcript(String title, List<TranscriptEntry> entries) {
    SessionInfo session = new SessionInfo(SESSION_ID, Path.of("/work/app"), ProviderId.OLLAMA,
        "qwen3.5:27b", title, STARTED, entries.size());
    return new SessionTranscript(session, entries, EXPORTED, List.of(), Map.of());
  }

  private static String golden(String resource) throws IOException {
    try (InputStream stream = Objects.requireNonNull(
        MarkdownTranscriptAdapterTest.class.getClassLoader().getResourceAsStream(resource))) {
      return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
