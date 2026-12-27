package dev.localllm.harness.infrastructure.in.cli;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import picocli.CommandLine;

import dev.localllm.harness.application.exception.LlmUnavailableException;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.TurnStatus;

import static org.assertj.core.api.Assertions.assertThat;

class HarnessCommandTest {

  private final CliTestContext context = new CliTestContext();

  @Test
  void execute_PrintModeWithInstalledModel_RunsOneTurnAndExitsWithZero() {
    // Arrange
    context.chatModel.respondWith(new ChatChunk.Content("hi"));

    // Act
    int exitCode = new CommandLine(context.command()).execute("-p", "say hi");

    // Assert
    assertThat(exitCode).isZero();
    ChatRequest request = context.chatModel.requests().getFirst();
    assertThat(request.model()).isEqualTo("qwen3.5:27b");
    assertThat(request.thinkingEnabled()).isTrue();
    assertThat(context.output.content()).containsExactly("hi");
  }

  @Test
  void execute_PrintModeInAgentMode_RunsAgentLoopWithTools() {
    // Arrange
    context.chatModel.thenCall(new ToolCall("c1", "read_file", "{\"path\":\"Calc.java\"}"))
        .thenAnswer(new ChatChunk.Content("add sums two numbers"));

    // Act
    int exitCode = new CommandLine(context.command())
        .execute("--mode", "AGENT", "--verbose", "-p", "what does add do?");

    // Assert
    assertThat(exitCode).isZero();
    assertThat(context.tools.executed()).extracting(ToolCall::name).containsExactly("read_file");
    assertThat(context.chatModel.requests().getFirst().tools()).isNotEmpty();
    assertThat(context.output.content()).containsExactly("add sums two numbers");
    assertThat(context.displayOptions.isVerbose()).isTrue();
  }

  @Test
  void execute_WithoutPrompt_ReadsInputUntilItEnds() {
    // Act
    int exitCode = new CommandLine(context.command()).execute();

    // Assert
    assertThat(exitCode).isZero();
    assertThat(context.terminal.plainText()).contains("● manual спрашивает перед изменениями");
  }

  @Test
  void execute_WithoutMode_RunsAgentTurnInManualMode() {
    // Arrange
    context.chatModel.respondWith(new ChatChunk.Content("hi"));

    // Act
    int exitCode = new CommandLine(context.command()).execute("-p", "say hi");

    // Assert
    assertThat(exitCode).isZero();
    assertThat(context.chatModel.requests().getFirst().tools()).isNotEmpty();
  }

  @Test
  void execute_ModeChatWithToolModel_FailsWithHint() {
    // Arrange
    StringWriter errors = new StringWriter();

    // Act
    int exitCode = new CommandLine(context.command()).setErr(new PrintWriter(errors, true))
        .execute("--mode", "chat", "-p", "hi");

    // Assert
    assertThat(exitCode).isEqualTo(CommandLine.ExitCode.USAGE);
    assertThat(context.chatModel.requests()).isEmpty();
    assertThat(errors.toString()).contains("выберите режим plan");
  }

  @Test
  void execute_ModeChatWithoutProjectOrTools_Chats() {
    // Arrange
    context.chatModel.respondWith(new ChatChunk.Content("hi"));
    context.chatModel.respondWith(new ChatChunk.Content("hi"));
    String chats = context.properties.chatsDirectory().toString();

    // Act
    int inChats = new CommandLine(context.command())
        .execute("--cwd", chats, "--mode", "chat", "-p", "hi");
    int withoutTools = new CommandLine(context.command())
        .execute("--model", "codellama:7b-instruct", "--mode", "chat", "-p", "hi");

    // Assert
    assertThat(inChats).isZero();
    assertThat(withoutTools).isZero();
  }

  @Test
  void execute_WithUnknownMode_FailsWithUsageError() {
    // Act
    int exitCode = new CommandLine(context.command()).execute("--mode", "turbo", "-p", "hi");

    // Assert
    assertThat(exitCode).isNotZero();
    assertThat(context.chatModel.requests()).isEmpty();
  }

  @Test
  void execute_AgentTurnHittingIterationLimit_ReportsLimitAndFails() {
    // Arrange
    for (int i = 0; i < 25; i++) {
      context.chatModel.thenCall(new ToolCall("c" + i, "glob", "{}"));
    }

    // Act
    int exitCode = new CommandLine(context.command()).execute("--mode", "agent", "-p", "loop");

    // Assert
    assertThat(exitCode).isOne();
    assertThat(context.terminal.plainText()).contains("Агент остановлен: 25 запросов");
  }

  @Test
  void execute_PrintModeWithNoThink_SendsThinkingDisabled() {
    // Arrange
    context.chatModel.respondWith(new ChatChunk.Content("hi"));

    // Act
    new CommandLine(context.command()).execute("--no-think", "-p", "say hi");

    // Assert
    assertThat(context.chatModel.requests().getFirst().thinkingEnabled()).isFalse();
  }

  @Test
  void execute_PrintModeWithModelWithoutThinking_TurnsThinkingOff() {
    // Arrange
    context.chatModel.respondWith(new ChatChunk.Content("hi"));

    // Act
    new CommandLine(context.command())
        .execute("--model", "codellama:7b-instruct", "-p", "say hi");

    // Assert
    ChatRequest request = context.chatModel.requests().getFirst();
    assertThat(request.model()).isEqualTo("codellama:7b-instruct");
    assertThat(request.thinkingEnabled()).isFalse();
  }

  @Test
  void execute_PrintModeWithMissingModel_ReportsAndExitsWithOne() {
    // Act
    int exitCode = new CommandLine(context.command()).execute("--model", "missing", "-p", "hi");

    // Assert
    assertThat(exitCode).isEqualTo(1);
    assertThat(context.chatModel.requests()).isEmpty();
    assertThat(context.terminal.plainText()).contains("✗ Модель missing не найдена");
  }

  @Test
  void execute_PrintModeWhenOllamaDown_ReportsAndExitsWithOne() {
    // Arrange
    context.chatModel.failWith(new LlmUnavailableException(ProviderId.OLLAMA, ProviderKind.OLLAMA, "http://localhost:11434",
        new IllegalStateException("refused")));

    // Act
    int exitCode = new CommandLine(context.command()).execute("-p", "hi");

    // Assert
    assertThat(exitCode).isEqualTo(1);
    assertThat(context.terminal.plainText())
        .contains("✗ Ollama недоступна на http://localhost:11434. Запустите: ollama serve");
  }

  @Test
  void execute_PrintModeWhenCancelled_ExitsWithOne() {
    // Arrange
    context.chatModel.respondWith(new ChatChunk.Content("par")).endWith(TurnStatus.CANCELLED);

    // Act
    int exitCode = new CommandLine(context.command()).execute("-p", "hi");

    // Assert
    assertThat(exitCode).isEqualTo(1);
  }

  @Test
  void execute_PrintModeWithProviderAnthropic_SendsToItsDefaultModel() {
    // Arrange
    CliTestContext anthropicContext = new CliTestContext(
        FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.ANTHROPIC);
    anthropicContext.chatModel.respondWith(new ChatChunk.Content("hi"));

    // Act
    int exitCode = new CommandLine(anthropicContext.command())
        .execute("--provider", "ANTHROPIC", "-p", "say hi");

    // Assert
    assertThat(exitCode).isZero();
    ChatRequest request = anthropicContext.chatModel.requests().getFirst();
    assertThat(request.provider()).isEqualTo(ProviderId.ANTHROPIC);
    assertThat(request.model()).isEqualTo("claude-opus-5-5");
  }

  @Test
  void execute_PrintModeWithUnavailableProvider_ReportsAndExitsWithOne() {
    // Act
    int exitCode = new CommandLine(context.command())
        .execute("--provider", "anthropic", "-p", "hi");

    // Assert
    assertThat(exitCode).isOne();
    assertThat(context.chatModel.requests()).isEmpty();
    assertThat(context.terminal.plainText())
        .contains("✗ Провайдер anthropic недоступен: задайте ANTHROPIC_API_KEY");
  }

  @Test
  void execute_WithUnknownProvider_FailsWithUsageError() {
    // Act
    int exitCode = new CommandLine(context.command()).execute("--provider", "openai", "-p", "hi");

    // Assert
    assertThat(exitCode).isNotZero();
    assertThat(context.chatModel.requests()).isEmpty();
  }

  @Test
  void execute_PrintModeWithResume_ContinuesLatestSessionAndItsModel() {
    // Arrange
    SessionId stored = SessionId.newId();
    context.catalog.register(new SessionInfo(stored, CliTestContext.CWD, ProviderId.OLLAMA,
        "codellama:7b-instruct", "earlier", Instant.parse("2026-10-29T10:00:00Z"), 2));
    context.conversation.append(stored, new ChatMessage(Role.USER, "earlier question"));
    context.conversation.append(stored, new ChatMessage(Role.ASSISTANT, "earlier answer"));
    context.chatModel.respondWith(new ChatChunk.Content("continued"));

    // Act
    int exitCode = new CommandLine(context.command())
        .execute("--cwd", CliTestContext.CWD.toString(), "--resume", "-p", "and now?");

    // Assert
    assertThat(exitCode).isZero();
    ChatRequest request = context.chatModel.requests().getFirst();
    assertThat(request.model()).isEqualTo("codellama:7b-instruct");
    assertThat(request.messages()).extracting(ChatMessage::content)
        .containsExactly("earlier question", "earlier answer", "and now?");
  }

  @Test
  void execute_ResumeWithoutStoredSessions_ReportsAndExitsWithOne() {
    // Act
    int exitCode = new CommandLine(context.command())
        .execute("--cwd", CliTestContext.CWD.toString(), "--resume", "-p", "hi");

    // Assert
    assertThat(exitCode).isEqualTo(1);
    assertThat(context.terminal.plainText()).contains("✗ Сессия не найдена");
  }

  @Test
  void execute_ListSubcommand_PrintsInstalledModelsMarkingDefaultAndExitsWithZero() {
    // Act
    int exitCode = context.commandLine().execute("list");

    // Assert
    assertThat(exitCode).isZero();
    assertThat(context.terminal.plainText())
        .contains("* qwen3.5:27b", "  codellama:7b-instruct");
    assertThat(context.chatModel.requests()).isEmpty();
  }

  @Test
  void execute_ListSubcommandWithProviderAnthropic_PrintsClaudeModels() {
    // Arrange
    CliTestContext anthropicContext = new CliTestContext(
        FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.ANTHROPIC);

    // Act
    int exitCode = anthropicContext.commandLine().execute("list", "--provider", "anthropic");

    // Assert
    assertThat(exitCode).isZero();
    assertThat(anthropicContext.terminal.plainText())
        .contains("* claude-opus-5-5")
        .doesNotContain("qwen3.5:27b");
  }

  @Test
  void execute_ListSubcommandWithUnavailableProvider_ReportsAndExitsWithOne() {
    // Act
    int exitCode = context.commandLine().execute("list", "--provider", "anthropic");

    // Assert
    assertThat(exitCode).isOne();
    assertThat(context.terminal.plainText())
        .contains("Провайдер anthropic недоступен: задайте ANTHROPIC_API_KEY");
  }

  @Test
  void execute_PsSubcommand_PrintsLoadedModelsAndExitsWithZero() {
    // Act
    int exitCode = context.commandLine().execute("ps");

    // Assert
    assertThat(exitCode).isZero();
    assertThat(context.terminal.plainText()).contains("qwen3.5:27b", "100% GPU");
  }

  @Test
  void execute_PsSubcommandWhenOllamaDown_ReportsAndExitsWithOne() {
    // Arrange
    context.runningModels.failWith(
        new LlmUnavailableException(ProviderId.OLLAMA, ProviderKind.OLLAMA, "http://localhost:11434", new IllegalStateException()));

    // Act
    int exitCode = context.commandLine().execute("ps");

    // Assert
    assertThat(exitCode).isOne();
    assertThat(context.terminal.plainText()).contains("Ollama недоступна");
  }

  @Test
  void normalize_WithEscapedNewlines_JoinsLinesAndTrims() {
    // Act
    String input = ReplRunner.normalize("  first\\\nsecond  ");

    // Assert
    assertThat(input).isEqualTo("first\nsecond");
  }
}
