package dev.localllm.harness.infrastructure.out.console;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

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
        "[reviewer] ✻ размышляет…", "[reviewer] ⏺ read_file(A.java)",
        "[reviewer]   ⎿ class A", "[reviewer] One", "[reviewer] Two", "  ⎿ failed", "");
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
        "[seeker#2] ⏸ ждёт записи: seeker", "  ⎿ [seeker#2] two", "", "  ⎿ [seeker] one", "",
        "⏺ agent_run(seeker, x)", "[seeker] Again");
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
        "[lead] ⏺ agent_run(seeker, y)", "[lead] ⏺ agent_run(seeker, z)",
        "[lead>seeker#2] Found", "[lead>seeker#2] Rest", "[lead]   ⎿ two", "  ⎿ one", "");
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
  void onToolCall_AfterAnswerText_PrintsCallWithArgumentValuesAndResultPreview() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onContent("Reading");
    adapter.onToolCall(new ToolCall("c1", "read_file",
        "{\"path\":\"src/Calc.java\",\"offset\":10,\"limit\":null}"));
    adapter.onToolResult(new ToolResult("c1", "read_file", "l1\nl2\nl3\nl4\nl5",
        false, false, Duration.ofMillis(12)));

    // Assert
    assertThat(terminal.plainText()).isEqualTo("""
        Reading

        ⏺ read_file(src/Calc.java, 10)
          ⎿ l1
            l2
            l3
            … ещё 2 строк (--verbose — полностью)

        """);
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
        .contains("⏺ glob(**/*.java)\n  ⎿ a\n    b\n    c\n    d\n    e\n")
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
        "✻ need the file\n\n⏺ list_dir()\n  ⎿ (пустой вывод)\n\n✻ next");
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
  void onToolResult_WithNumberedLines_KeepsIndentAndReplacesTabs() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onToolResult(new ToolResult("c1", "read_file", "     1\tclass A {}\n",
        false, false, Duration.ZERO));

    // Assert
    assertThat(terminal.plainText()).isEqualTo("  ⎿      1  class A {}\n\n");
  }

  @Test
  void onToolResult_OfEditFile_ShowsWholeDiffColored() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);
    String diff = "Edited A.java\n@@ -1,3 +1,3 @@\n a\n-b\n+c\n d\n";

    // Act
    adapter.onToolResult(new ToolResult("c1", "edit_file", diff, false, false, Duration.ZERO));

    // Assert
    assertThat(terminal.plainText()).isEqualTo(
        "  ⎿ Edited A.java\n    @@ -1,3 +1,3 @@\n     a\n    -b\n    +c\n     d\n\n");
    assertThat(terminal.rawText()).contains("32m+c").contains("31m-b");
  }

  @Test
  void onToolCall_WithInvalidJsonArguments_ShowsThemAsIs() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive();
    ConsoleTurnOutputAdapter adapter = adapter(terminal, ThinkingDisplay.STREAM);

    // Act
    adapter.onToolCall(new ToolCall("c1", "grep", "not json"));

    // Assert
    assertThat(terminal.plainText()).isEqualTo("⏺ grep(not json)\n");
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
    assertThat(terminal.plainText()).isEqualTo("◆ База знаний: фрагментов — 3 (docs, notes)\n\n"
        + "◆ База знаний: ничего не найдено\n\n");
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
}
