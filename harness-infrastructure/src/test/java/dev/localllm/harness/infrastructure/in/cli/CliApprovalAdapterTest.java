package dev.localllm.harness.infrastructure.in.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.jline.terminal.Terminal;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.localllm.harness.application.model.AgentFile;
import dev.localllm.harness.application.model.ApprovalDecision;
import dev.localllm.harness.application.model.ApprovalReason;
import dev.localllm.harness.application.model.ApprovalRequest;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.PermissionRule;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.port.out.TurnOutputPort;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.TestTerminals;
import dev.localllm.harness.infrastructure.config.DisplayOptions;
import dev.localllm.harness.infrastructure.out.console.ConsoleTurnOutputAdapter;

import static org.assertj.core.api.Assertions.assertThat;

class CliApprovalAdapterTest {

  private static final ToolCall COMMAND =
      new ToolCall("c1", "run_command", "{\"command\":\"./gradlew test\"}");
  private static final PermissionRule RULE = new PermissionRule("run_command", "./gradlew test");

  @TempDir
  private Path project;
  private final TestTerminals.Captured terminal = TestTerminals.interactive();
  private final DisplayOptions displayOptions = new DisplayOptions();
  private final ConsoleTurnOutputAdapter console = new ConsoleTurnOutputAdapter(
      terminal.terminal(), TestProperties.create(Path.of("build/harness-home"), false),
      displayOptions);

  @Test
  void request_Command_ShowsItAndTheRule() {
    // Act
    ApprovalDecision decision = ask(FakeConsolePrompt.answering("1"), COMMAND, RULE).join();

    // Assert
    assertThat(decision).isEqualTo(ApprovalDecision.allow());
    assertThat(terminal.plainText()).contains("? Разрешить run_command?", "    ./gradlew test\n",
        "2 — разрешать всегда: run_command(./gradlew test)");
  }

  @Test
  void request_AlwaysOrRejectWithReason_ReturnsTheDecision() {
    // Act & Assert
    assertThat(ask(FakeConsolePrompt.answering("2"), COMMAND, RULE).join())
        .isEqualTo(ApprovalDecision.alwaysAllow());
    assertThat(ask(FakeConsolePrompt.answering("3 возьми  maven"), COMMAND, RULE).join())
        .isEqualTo(ApprovalDecision.reject("возьми  maven"));
  }

  @Test
  void request_AgentTheModelChose_ShowsItsNameAndTaskWithoutALastingConsent() {
    // Arrange
    ApprovalRequest request = new ApprovalRequest(SessionId.newId(), project,
        new ToolCall("c", "agent_run", "{\"agent\":\"reviewer\",\"task\":\"Проверь A.java\"}"),
        ApprovalReason.AGENT_RUN, null, null);

    // Act
    new CliApprovalAdapter(FakeConsolePrompt.answering("1"), displayOptions, terminal.terminal(),
        console)
        .request(request);

    // Assert
    assertThat(terminal.plainText()).contains("Модель выбрала агента. Запустить?",
        "agent: reviewer", "task: Проверь A.java", "1 — разрешить · 3 [причина] — отклонить");
  }

  @Test
  void request_CallOfAnAgent_NamesTheAgent() {
    // Arrange
    ApprovalRequest request = new ApprovalRequest(SessionId.newId(), project, COMMAND,
        ApprovalReason.MODE, null, new SubAgentCall("a1", null, "reviewer"));

    // Act
    new CliApprovalAdapter(FakeConsolePrompt.answering("1"), displayOptions, terminal.terminal(),
        console)
        .request(request);

    // Assert
    assertThat(terminal.plainText()).startsWith("? [reviewer] Разрешить run_command?");
  }

  @Test
  void request_OtherAgentsAtWork_PrintsTheirOutputAfterTheAnswer() {
    // Arrange
    console.onToolCall(new ToolCall("a1", "agent_run", "{\"agent\":\"reviewer\",\"task\":\"x\"}"));
    console.onToolCall(new ToolCall("a2", "agent_run", "{\"agent\":\"reviewer\",\"task\":\"y\"}"));
    TurnOutputPort other = console.subAgent(new SubAgentCall("a1", null, "reviewer"))
        .orElseThrow();
    ApprovalRequest request = new ApprovalRequest(SessionId.newId(), project, COMMAND,
        ApprovalReason.MODE, null, new SubAgentCall("a2", null, "reviewer"));
    FakeConsolePrompt prompt = FakeConsolePrompt.answering("1");
    prompt.beforeAnswer(() -> other.onContent("Found it\n"));

    // Act
    new CliApprovalAdapter(prompt, displayOptions, terminal.terminal(), console)
        .request(request);

    // Assert
    assertThat(terminal.plainText()).contains("? [reviewer#2] Разрешить run_command?")
        .endsWith("отклонить\n[reviewer] Found it\n");
  }

  @Test
  void request_UnclearAnswers_AsksAgainAndThenRejects() {
    // Arrange
    FakeConsolePrompt clear = FakeConsolePrompt.answering("да", "2", "1");
    FakeConsolePrompt ended = FakeConsolePrompt.answering();

    // Act & Assert
    assertThat(ask(clear, COMMAND, null).join()).isEqualTo(ApprovalDecision.allow());
    assertThat(ask(ended, COMMAND, null).join()).isEqualTo(ApprovalDecision.reject(""));
    assertThat(ended.questions()).hasSize(3);
    assertThat(terminal.plainText()).doesNotContain("разрешать всегда");
  }

  @Test
  void request_Plan_ShowsItAndKeepsTheChosenMode() {
    // Arrange
    ToolCall plan = new ToolCall("c1", "present_plan", "{\"plan\":\"# Цель\\n1. Файл\"}");
    ApprovalRequest request = new ApprovalRequest(
        SessionId.newId(), project, plan, ApprovalReason.PLAN, null, null);
    CliApprovalAdapter adapter = new CliApprovalAdapter(
        FakeConsolePrompt.answering("2", "1", "3 добавь тесты"), displayOptions,
        terminal.terminal(), console);

    // Act & Assert
    assertThat(adapter.request(request).join()).isEqualTo(ApprovalDecision.alwaysAllow());
    assertThat(adapter.takePlanMode()).contains(PermissionMode.ACCEPT_EDITS);
    assertThat(adapter.request(request).join()).isEqualTo(ApprovalDecision.allow());
    assertThat(adapter.takePlanMode()).contains(PermissionMode.MANUAL);
    assertThat(adapter.request(request).join())
        .isEqualTo(ApprovalDecision.reject("добавь тесты"));
    assertThat(adapter.takePlanMode()).isEmpty();
    assertThat(terminal.plainText())
        .contains("? Выполнить план?", "    # Цель\n    1. Файл\n", "доработать");
  }

  @Test
  void request_EditFile_ShowsTheDiff() throws IOException {
    // Arrange
    Files.writeString(project.resolve("a.txt"), "one\ntwo\n");
    ToolCall edit = new ToolCall("c1", "edit_file",
        "{\"path\":\"a.txt\",\"oldText\":\"two\",\"newText\":\"three\"}");

    // Act
    ask(FakeConsolePrompt.answering("1"), edit, null);

    // Assert
    assertThat(terminal.plainText())
        .contains(project.resolve("a.txt").toString(), "    -two\n    +three\n");
    assertThat(project.resolve("a.txt")).hasContent("one\ntwo\n");
  }

  @Test
  void request_LongNewFile_ShortensTheDiffUnlessVerbose() {
    // Arrange
    String content = IntStream.range(0, 60).mapToObj(i -> "line" + i)
        .collect(Collectors.joining("\\n"));
    ToolCall write = new ToolCall("c1", "write_file",
        "{\"path\":\"new.txt\",\"content\":\"" + content + "\"}");

    // Act
    ask(FakeConsolePrompt.answering("1"), write, null);
    String shortened = terminal.plainText();
    displayOptions.setVerbose(true);
    ask(FakeConsolePrompt.answering("1"), write, null);

    // Assert
    assertThat(shortened).contains("+line0\n", "… ещё 21 строк").doesNotContain("+line59");
    assertThat(terminal.plainText()).contains("+line59");
  }

  @Test
  void request_EditThatCannotSucceed_ShowsTheArguments() {
    // Arrange
    ToolCall edit = new ToolCall("c1", "edit_file",
        "{\"path\":\"none.txt\",\"oldText\":\"two\",\"newText\":\"three\"}");

    // Act
    ask(FakeConsolePrompt.answering("1"), edit, null);

    // Assert
    assertThat(terminal.plainText()).contains("path: none.txt", "oldText: two", "newText: three");
  }

  @Test
  void request_ControlCharacters_AreShownAsText() {
    // Arrange
    ToolCall call = new ToolCall("c1", "run_command",
        "{\"command\":\"rm -rf ~ \\u001b[2K\\u202e#\"}");

    // Act
    ask(FakeConsolePrompt.answering("3"), call, null);

    // Assert
    assertThat(terminal.plainText()).contains("rm -rf ~ �[2K�#");
  }

  @Test
  void request_NoTerminal_FailsWithoutAsking() {
    // Arrange
    FakeConsolePrompt prompt = FakeConsolePrompt.piped("1");

    // Act
    CompletableFuture<ApprovalDecision> answer = ask(prompt, COMMAND, RULE);

    // Assert
    assertThat(answer).isCompletedExceptionally();
    assertThat(prompt.questions()).isEmpty();
  }

  @Test
  void request_CtrlC_CancelsTheTurn() {
    // Arrange
    AtomicBoolean cancelled = new AtomicBoolean();
    terminal.terminal().handle(Terminal.Signal.INT, _ -> cancelled.set(true));

    // Act
    CompletableFuture<ApprovalDecision> answer =
        ask(FakeConsolePrompt.interrupted(), COMMAND, RULE);

    // Assert
    assertThat(answer).isCancelled();
    assertThat(cancelled).isTrue();
  }

  private CompletableFuture<ApprovalDecision> ask(FakeConsolePrompt prompt, ToolCall call,
      @Nullable PermissionRule rule) {
    return new CliApprovalAdapter(prompt, displayOptions, terminal.terminal(), console).request(
        new ApprovalRequest(SessionId.newId(), project, call, ApprovalReason.MODE, rule, null));
  }

  @Test
  void request_NewAgent_ShowsThePathAndTheWholeFileWithoutALastingConsent() {
    // Arrange
    String role = "line\n".repeat(CliApprovalAdapter.DIFF_LINES) + "last line";
    Path file = project.resolve(".harness/agents/tester.md");
    ApprovalRequest request = new ApprovalRequest(SessionId.newId(), project,
        new ToolCall("c", "agent_create", "{}"), ApprovalReason.AGENT_CREATE, null, null,
        new AgentFile(file, role));

    // Act
    ApprovalDecision decision = new CliApprovalAdapter(FakeConsolePrompt.answering("1"),
        displayOptions, terminal.terminal(), console).request(request).join();

    // Assert
    assertThat(decision).isEqualTo(ApprovalDecision.allow());
    assertThat(terminal.plainText()).contains("Модель хочет создать агента. Записать файл?",
        "+++ " + file, "+last line", "1 — разрешить · 3 [причина] — отклонить");
  }
}
