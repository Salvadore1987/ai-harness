package dev.localllm.harness.infrastructure.out.console;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

import org.jline.terminal.Size;
import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.KnowledgeProgressResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.MemoryChangeAction;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.out.TurnOutputPort;
import dev.localllm.harness.infrastructure.TestTerminals;
import dev.localllm.harness.infrastructure.config.DisplayOptions;
import dev.localllm.harness.infrastructure.config.HarnessProperties.ThinkingDisplay;

import static org.assertj.core.api.Assertions.assertThat;

class ConsoleTurnOutputAdapterTest {

  private static final MemoryEntryResult MEMORY_ENTRY = new MemoryEntryResult(
      "01940000-0000-7000-8000-0000000000aa", "000000aa", MemoryScope.GLOBAL, null,
      "Отвечай кратко", Instant.parse("2026-12-18T10:00:00Z"),
      Instant.parse("2026-12-18T10:00:00Z"), null);

  private static final String ERASE_LINE_ABOVE = "\u001b[A\u001b[K";

  private final ByteArrayOutputStream diagnostics = new ByteArrayOutputStream();
  private final DisplayOptions displayOptions = new DisplayOptions();

  @Test
  void onThinking_WithStreamDisplay_PrintsDimPrefixedReasoningBeforeAnswer() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onThinking("Let me ");
    adapter.onThinking("think");
    adapter.onContent("42");
    adapter.onComplete(result(TurnStatus.COMPLETED));

    // Assert
    assertThat(terminal.plainText()).isEqualTo("✻ Let me think\n\n42\n");
    assertThat(terminal.rawText()).contains("\u001B[");
  }

  @Test
  void subAgent_Work_IsPrintedInWholeLinesAfterItsName() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);
    ToolCall run = new ToolCall("a1", "agent_run", "{}");
    adapter.onToolCall(run);

    // Act
    TurnOutputPort agent = adapter.subAgent(new SubAgentCall("a1", null, "reviewer"))
        .orElseThrow();
    agent.onThinking("Let me ");
    agent.onThinking("think");
    agent.onToolCall(new ToolCall("r1", "read_file", "{\"path\":\"A.java\"}"));
    agent.onToolResult(new ToolResult("r1", "read_file", "class A", false, false, Duration.ZERO));
    agent.onContent("One\nTw");
    agent.onContent("o");
    adapter.onToolResult(ToolResult.rejected(run, "failed"));

    // Assert
    assertThat(terminal.plainText().lines().skip(1)).containsExactly(
        "[reviewer] ✻ размышляет…", "[reviewer] ⏺ Чтение A.java",
        "[reviewer]   ⎿ class A", "[reviewer] One", "[reviewer] Two", "✗ Агент", "  ⎿ failed");
  }

  @Test
  void subAgent_SameAgentTwiceInOneAnswer_IsNumbered() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);
    ToolCall first = new ToolCall("a1", "agent_run", "{\"agent\":\"seeker\",\"task\":\"x\"}");
    ToolCall second = new ToolCall("a2", "agent_run", "{\"agent\":\"seeker\",\"task\":\"y\"}");
    adapter.onToolCall(first);
    adapter.onToolCall(second);

    // Act
    TurnOutputPort other =
        adapter.subAgent(new SubAgentCall("a2", null, "seeker")).orElseThrow();
    other.onAgentWaiting("seeker");
    other.onAgentWaiting(null);
    adapter.onToolResult(ToolResult.rejected(second, "two"));
    adapter.onToolResult(ToolResult.rejected(first, "one"));
    adapter.onToolCall(first);
    adapter.subAgent(new SubAgentCall("a1", null, "seeker")).orElseThrow().onContent("Again\n");

    // Assert
    assertThat(terminal.plainText().lines().skip(2)).containsExactly(
        "[seeker#2] ⏸ ждёт записи: seeker", "✗ Агент seeker: y", "  ⎿ [seeker#2] two",
        "✗ Агент seeker: x", "  ⎿ [seeker] one", "● Агент seeker: x", "[seeker] Again");
  }

  @Test
  void subAgent_CalledByAnAgent_IsPrintedAfterThePathOfItsCallers() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);
    adapter.onToolCall(new ToolCall("a1", "agent_run", "{\"agent\":\"lead\",\"task\":\"x\"}"));
    TurnOutputPort lead = adapter.subAgent(new SubAgentCall("a1", null, "lead")).orElseThrow();
    lead.onToolCall(new ToolCall("b1", "agent_run", "{\"agent\":\"seeker\",\"task\":\"y\"}"));
    lead.onToolCall(new ToolCall("b2", "agent_run", "{\"agent\":\"seeker\",\"task\":\"z\"}"));
    SubAgentCall second = new SubAgentCall("b2", "a1", "seeker");

    // Act
    lead.subAgent(second).orElseThrow().onContent("Found\nRest");
    String label = adapter.labelOf(second);
    lead.onToolResult(
        new ToolResult("b2", "agent_run", "two", false, false, Duration.ZERO));
    adapter.onToolResult(
        new ToolResult("a1", "agent_run", "one", false, false, Duration.ZERO));

    // Assert
    assertThat(label).isEqualTo("lead>seeker#2");
    assertThat(terminal.plainText().lines().skip(1)).containsExactly(
        "[lead] ⏺ Агент seeker: y", "[lead] ⏺ Агент seeker: z",
        "[lead>seeker#2] Found", "[lead>seeker#2] Rest", "[lead]   ⎿ two",
        "✓ Агент lead: x", "  ⎿ one");
  }

  @Test
  void onThinking_WithSummaryDisplay_PrintsOneSummaryLine() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.SUMMARY);

    // Act
    adapter.onThinking("a".repeat(35));
    adapter.onContent("answer");
    adapter.onComplete(result(TurnStatus.COMPLETED));

    // Assert
    assertThat(terminal.plainText())
        .matches("(?s)✻ размышлял \\d+\\.\\d с \\(~10 токенов\\)\nanswer\n")
        .doesNotContain("aaaa");
  }

  @Test
  void onThinking_OnNonInteractiveTerminal_KeepsStdoutForTheAnswerOnly() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.dumb();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onThinking("reasoning");
    adapter.onContent("Hi");
    adapter.onComplete(result(TurnStatus.COMPLETED));

    // Assert
    assertThat(terminal.plainText()).isEqualTo("Hi\n");
    assertThat(diagnostics.toString(StandardCharsets.UTF_8)).startsWith("✻ размышлял");
  }

  @Test
  void onComplete_WhenCancelled_PrintsStoppedNotice() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onContent("part");
    adapter.onComplete(result(TurnStatus.CANCELLED));

    // Assert
    assertThat(terminal.plainText()).isEqualTo("part\n⏹ генерация остановлена\n");
  }

  @Test
  void onComplete_WhenInterruptedDuringThinking_ClosesReasoningAndWarns() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onThinking("hmm");
    adapter.onComplete(result(TurnStatus.INTERRUPTED));

    // Assert
    assertThat(terminal.plainText())
        .isEqualTo("✻ hmm\n\n⚠ ответ прерван: соединение с Ollama оборвалось\n");
  }

  @Test
  void onCompaction_WithSummary_PrintsTokenReduction() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onCompaction(new CompactionResult(true, true, 52000, 8000));

    // Assert
    assertThat(terminal.plainText()).isEqualTo("↻ история сжата: ~52000 → ~8000 токенов\n");
  }

  @Test
  void onCompaction_WhenNothingToCompact_Warns() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onCompaction(new CompactionResult(false, false, 60000, 60000));

    // Assert
    assertThat(terminal.plainText()).startsWith("⚠ контекст почти заполнен");
  }

  @Test
  void onToolCall_AfterAnswerText_ReplacesTheRunningCallWithTheFinishedOne() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onContent("Reading");
    adapter.onToolCall(new ToolCall("c1", "read_file",
        "{\"path\":\"src/Calc.java\",\"offset\":10,\"limit\":null}"));
    adapter.onToolResult(new ToolResult("c1", "read_file",
        "    10\tl1\n    11\tl2\n[lines 10-11 of 40; use offset to read more]\n",
        false, false, Duration.ofMillis(12)));

    // Assert
    assertThat(terminal.plainText()).isEqualTo("""
        Reading

        ● Чтение src/Calc.java
        ✓ Чтение src/Calc.java  2 строки
        """);
    assertThat(terminal.rawText()).containsOnlyOnce(ERASE_LINE_ABOVE);
  }

  @Test
  void onToolResult_WhenVerbose_PrintsWholeOutputAndDuration() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);
    displayOptions.setVerbose(true);

    // Act
    adapter.onToolCall(new ToolCall("c1", "glob", "{\"pattern\":\"**/*.java\"}"));
    adapter.onToolResult(new ToolResult("c1", "glob", "a\nb\nc\nd\ne",
        false, true, Duration.ofMillis(1500)));

    // Assert
    assertThat(terminal.plainText())
        .contains("✓ Поиск **/*.java\n  ⎿ a\n    b\n    c\n    d\n    e\n")
        .contains("1.5 с · вывод обрезан");
  }

  @Test
  void onToolCall_DuringThinking_EndsThinkingFirst() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onThinking("need the file");
    adapter.onToolCall(new ToolCall("c1", "list_dir", "{}"));
    adapter.onToolResult(new ToolResult("c1", "list_dir", "", true, false, Duration.ZERO));
    adapter.onThinking("next");

    // Assert
    assertThat(terminal.plainText()).isEqualTo(
        "✻ need the file\n\n● Чтение\n✗ Чтение\n\n✻ next");
  }

  @Test
  void onToolCall_OnNonInteractiveTerminal_PrintsCallsToDiagnostics() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.dumb();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onToolCall(new ToolCall("c1", "glob", "{\"pattern\":\"*.java\"}"));
    adapter.onToolResult(new ToolResult("c1", "glob", "A.java", false, false, Duration.ZERO));
    adapter.onContent("answer");
    adapter.onComplete(result(TurnStatus.COMPLETED));

    // Assert
    assertThat(terminal.plainText()).isEqualTo("answer\n");
    assertThat(diagnostics.toString(StandardCharsets.UTF_8))
        .isEqualTo("⏺ glob(*.java)\n  ⎿ A.java\n");
  }

  @Test
  void onToolResult_WithControlCharacters_KeepsIndentAndShowsThemAsText() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onToolResult(new ToolResult("c1", "grep", "     1\tclass A\u202e {}\n",
        false, false, Duration.ZERO));

    // Assert
    assertThat(terminal.plainText()).isEqualTo("✓ Поиск\n  ⎿      1  class A� {}\n");
  }

  @Test
  void onToolResult_OfAnEditNobodyWasAskedAbout_ShowsTheDiff() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);
    String diff = "Edited A.java\n@@ -1,3 +1,3 @@\n a\n-b\n+c\n d\n";

    // Act
    adapter.onToolResult(new ToolResult("c1", "edit_file", diff, false, false, Duration.ZERO));

    // Assert
    assertThat(terminal.plainText()).isEqualTo(
        "✓ Правка  +1 −1\n     1   a\n     2 - b\n     2 + c\n     3   d\n");
  }

  @Test
  void onToolCall_WithInvalidJsonArguments_ShowsThemAsIs() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onToolCall(new ToolCall("c1", "grep", "not json"));

    // Assert
    assertThat(terminal.plainText()).isEqualTo("● Поиск not json\n");
  }

  private ConsoleTurnOutputAdapter adapter(
      TestTerminals.Captured terminal, ThinkingDisplay display) {
    return new ConsoleTurnOutputAdapter(terminal.terminal(), display,
        new PrintStream(diagnostics, true, StandardCharsets.UTF_8), displayOptions);
  }

  private static TurnResult result(TurnStatus status) {
    return new TurnResult("", status, 1, 1, Duration.ofSeconds(1));
  }

  @Test
  void onMemoryChanged_Saved_PrintsScopeIdAndText() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onMemoryChanged(new MemoryChangeResult(MemoryChangeAction.SAVED, MEMORY_ENTRY));

    // Assert
    assertThat(terminal.plainText())
        .isEqualTo("◆ Запомнено (общая): 000000aa  Отвечай кратко\n");
  }

  @Test
  void onMemoryChanged_Forgotten_PrintsIdAndText() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onMemoryChanged(new MemoryChangeResult(MemoryChangeAction.FORGOTTEN, MEMORY_ENTRY));

    // Assert
    assertThat(terminal.plainText()).isEqualTo("◆ Забыто: 000000aa  Отвечай кратко\n");
  }

  @Test
  void onToolResult_KnowledgeSearch_PrintsFragmentsByCollection() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);
    String output = """
        [docs] /docs/a.md, lines 1-3, similarity 0.91
        text [docs]

        [docs] /docs/b.md, lines 4-9, similarity 0.80
        text

        [notes] /notes.md, lines 1-1, similarity 0.70
        text""";

    // Act
    adapter.onToolResult(new ToolResult("c1", "knowledge_search", output, false, false,
        Duration.ZERO));
    adapter.onToolResult(new ToolResult("c2", "knowledge_search",
        "Nothing found in the knowledge base.", false, false, Duration.ZERO));

    // Assert
    assertThat(terminal.plainText()).isEqualTo("✓ База знаний  фрагментов — 3 (docs, notes)\n"
        + "✓ База знаний  ничего не найдено\n");
  }

  @Test
  void onKnowledgeProgress_RedrawsOneLineAndClearsItAtTheEnd() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onKnowledgeProgress(new KnowledgeProgressResult("id", "docs", 1, 2));
    adapter.onKnowledgeProgress(new KnowledgeProgressResult("id", "docs", 2, 2));

    // Assert
    assertThat(terminal.rawText()).contains("↻ docs: 1 из 2 документов")
        .endsWith("\u001b[K\r").doesNotContain("\n");
  }

  @Test
  void onKnowledgeProgress_OnNonInteractiveTerminal_PrintsNothing() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.dumb();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onKnowledgeProgress(new KnowledgeProgressResult("id", "docs", 1, 2));

    // Assert
    assertThat(terminal.rawText()).isEmpty();
  }

  @Test
  void onToolResult_AfterAQuestion_DoesNotRepeatTheDiffAndKeepsTheQuestion() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);
    ToolCall edit = new ToolCall("c1", "edit_file", "{\"path\":\"A.java\",\"oldText\":\"b\"}");
    adapter.onToolCall(edit);
    adapter.holdingOutput(() -> "yes");
    adapter.onAnswer(edit, true);

    // Act
    adapter.onToolResult(new ToolResult("c1", "edit_file",
        "Edited A.java\n@@ -1,1 +1,1 @@\n-b\n+c\n", false, false, Duration.ZERO));
    adapter.onContent("Done");

    // Assert
    assertThat(terminal.plainText())
        .isEqualTo("● Правка A.java\n✓ Правка A.java  +1 −1\n\nDone");
    assertThat(terminal.rawText()).doesNotContain(ERASE_LINE_ABOVE);
  }

  @Test
  void onToolResult_Rejected_HidesTheTextForTheModel() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);
    ToolCall plan = new ToolCall("p1", "present_plan", "{\"plan\":\"# Steps\"}");
    adapter.onToolCall(plan);
    adapter.onAnswer(plan, false);

    // Act
    adapter.onToolResult(ToolResult.rejected(plan, "Stay in plan mode"));

    // Assert
    assertThat(terminal.plainText()).isEqualTo("● План\n✗ План  отклонено\n");
  }

  @Test
  void onToolResult_OfACommand_ShowsTheOutputAndOnlyAFailedExitCode() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onToolResult(command("exit code: 0\nstdout:\n\u001b[32mok\u001b[0m\n"));
    adapter.onToolResult(command("exit code: 0\n"));
    adapter.onToolResult(command("exit code: 2\nstderr:\nno file\n"));

    // Assert
    assertThat(terminal.plainText()).isEqualTo("✓ Команда\n  ⎿ ok\n✓ Команда\n"
        + "✗ Команда  exit code: 2\n  ⎿ stderr:\n    no file\n");
  }

  @Test
  void onToolCall_LongArgument_IsCutToTheWindowAndKeepsTheDetail() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    terminal.terminal().setSize(new Size(40, 20));
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);
    adapter.onToolCall(new ToolCall("c1", "read_file", "{\"path\":\"" + "a".repeat(90) + "\"}"));

    // Act
    adapter.onToolResult(
        new ToolResult("c1", "read_file", "     1\tx\n", false, false, Duration.ZERO));

    // Assert
    assertThat(terminal.plainText().lines()).allMatch(line -> line.length() == 39)
        .last().asString().endsWith("a…  1 строка");
  }

  @Test
  void onMemoryChanged_ByATool_TakesThePlaceOfTheCall() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);
    adapter.onToolCall(new ToolCall("m1", "memory_save", "{\"text\":\"Отвечай кратко\"}"));

    // Act
    adapter.onMemoryChanged(new MemoryChangeResult(MemoryChangeAction.SAVED, MEMORY_ENTRY));
    adapter.onToolResult(
        new ToolResult("m1", "memory_save", "Saved", false, false, Duration.ZERO));

    // Assert
    assertThat(terminal.plainText()).isEqualTo(
        "● Память Отвечай кратко\n◆ Запомнено (общая): 000000aa  Отвечай кратко\n");
    assertThat(terminal.rawText()).containsOnlyOnce(ERASE_LINE_ABOVE);
  }

  @Test
  void onToolCall_OfAnMcpServer_NamesTheServerAndTheTool() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();

    // Act
    adapter(terminal, ThinkingDisplay.STREAM)
        .onToolCall(new ToolCall("c1", "mcp__clock__time_now", "{\"zone\":\"Europe/Moscow\"}"));

    // Assert
    assertThat(terminal.plainText()).isEqualTo("● clock · time_now Europe/Moscow\n");
  }

  @Test
  void startTurn_UntilTheAnswer_ShowsWhatGoesOnAndTheStatus() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    terminal.terminal().setSize(new Size(80, 20));
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.startTurn(new StatusLine("manual", "qwen", 7));
    String waiting = terminal.plainText();
    adapter.onToolCall(new ToolCall("c1", "glob", "{}"));
    adapter.changeMode("accept-edits");
    adapter.endTurn();

    // Assert
    assertThat(waiting).contains("Думаю… 0 с · Ctrl+C остановить", "● manual", "контекст 7 %");
    assertThat(terminal.plainText()).contains("Работаю…", "accept-edits");
    assertThat(terminal.rawText()).contains("\u001b[1;18r").endsWith("\u001b[1;20r\u001b8");
  }

  @Test
  void holdingOutput_DuringATurn_TakesTheRowsAwayForTheQuestion() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    terminal.terminal().setSize(new Size(80, 20));
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);
    adapter.startTurn(new StatusLine("manual", "qwen", null));

    // Act
    String during = adapter.holdingOutput(() -> {
      int before = terminal.rawText().length();
      sleepForFrames();
      return terminal.rawText().substring(before);
    });
    int resumed = terminal.rawText().length();
    sleepForFrames();
    String after = terminal.rawText().substring(resumed);
    adapter.endTurn();
    int ended = terminal.rawText().length();
    sleepForFrames();

    // Assert
    assertThat(during).isEmpty();
    assertThat(after).isNotEmpty();
    assertThat(terminal.rawText()).hasSize(ended).contains("\u001b[1;20r");
  }

  @Test
  void endTurn_AfterAFailureInTheMiddleOfALine_EndsTheLine() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    // Too low a window for the rows.
    terminal.terminal().setSize(new Size(80, 4));
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);
    adapter.startTurn(new StatusLine("manual", "qwen", null));
    adapter.onContent("part");

    // Act
    adapter.endTurn();

    // Assert
    assertThat(terminal.plainText()).isEqualTo("part\n");
  }

  @Test
  void startTurn_OnNonInteractiveTerminal_PrintsNothing() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.dumb();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.startTurn(new StatusLine("manual", "qwen", 1));
    adapter.endTurn();

    // Assert
    assertThat(terminal.rawText()).isEmpty();
    assertThat(diagnostics.size()).isZero();
  }

  private static void sleepForFrames() {
    try {
      Thread.sleep(350);
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  private static ToolResult command(String output) {
    return new ToolResult("c1", "run_command", output, false, false, Duration.ZERO);
  }
}
