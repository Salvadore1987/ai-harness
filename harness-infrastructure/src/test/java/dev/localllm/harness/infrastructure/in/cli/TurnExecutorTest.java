package dev.localllm.harness.infrastructure.in.cli;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.infrastructure.in.shared.SessionMode;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

import static org.assertj.core.api.Assertions.assertThat;

class TurnExecutorTest {

  private static final ToolCall PLAN =
      new ToolCall("c1", "present_plan", "{\"plan\":\"1. Файл\"}");

  private final CliTestContext context = new CliTestContext();
  private final SessionState session = context.session();

  @BeforeEach
  void setUp() {
    session.setMode(SessionMode.PLAN);
  }

  @Test
  void execute_PlanApproved_SessionGoesOnInTheChosenMode() {
    // Arrange
    context.prompt = FakeConsolePrompt.answering("2");
    context.chatModel.thenCall(PLAN).thenAnswer(new ChatChunk.Content("Готово"));

    // Act
    context.turnExecutor().execute(session, "Создай файл");

    // Assert
    assertThat(session.getMode()).isEqualTo(SessionMode.ACCEPT_EDITS);
    assertThat(context.terminal.plainText()).contains("Режим: accept-edits");
  }

  @Test
  void execute_PlanRejected_SessionStaysInPlanMode() {
    // Arrange
    context.prompt = FakeConsolePrompt.answering("3 добавь тесты");
    context.chatModel.thenCall(PLAN).thenAnswer(new ChatChunk.Content("Хорошо"));

    // Act
    context.turnExecutor().execute(session, "Создай файл");

    // Assert
    assertThat(session.getMode()).isEqualTo(SessionMode.PLAN);
    assertThat(context.output.toolResults().getFirst().output()).endsWith("добавь тесты");
  }
}
