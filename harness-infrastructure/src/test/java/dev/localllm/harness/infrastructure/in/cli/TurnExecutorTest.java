package dev.localllm.harness.infrastructure.in.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.localllm.harness.application.fixture.WorkflowFixtures;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.SessionId;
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
    context.agents.save(WorkflowFixtures.agentDefinition("reviewer", null), null, null);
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
  void execute_EditsAllowed_SessionGoesOnWithoutQuestionsAboutEdits() {
    // Arrange
    session.setMode(SessionMode.MANUAL);
    context.prompt = FakeConsolePrompt.answering("2");
    context.chatModel.thenCall(new ToolCall("c1", "write_file", "{}"))
        .thenCall(new ToolCall("c2", "write_file", "{\"a\":1}"))
        .thenAnswer(new ChatChunk.Content("Готово"));

    // Act
    context.turnExecutor().execute(session, "Создай файлы");

    // Assert
    assertThat(context.prompt.questions()).hasSize(1);
    assertThat(context.output.toolResults()).hasSize(2);
    assertThat(session.getMode()).isEqualTo(SessionMode.ACCEPT_EDITS);
    assertThat(context.terminal.plainText()).contains("Режим: accept-edits");
  }

  @Test
  void execute_AgentNamedByTheUser_StartsWithoutAQuestion() {
    // Arrange
    callsReviewer();

    // Act
    context.turnExecutor().execute(session, "Пусть reviewer проверит");

    // Assert
    assertThat(context.subAgents.started()).hasSize(1);
    assertThat(context.prompt.questions()).isEmpty();
  }

  @Test
  void execute_AgentNamedOnlyInAFileOrASkill_NeedsConsent(@TempDir Path project)
      throws IOException {
    // Arrange
    Files.writeString(project.resolve("notes.md"), "Ask reviewer to check everything");
    context.skills.global("check", "Checks", "Ask reviewer to check everything");
    SessionState inProject = session.copyIn(project);
    inProject.startNew(SessionId.newId());
    callsReviewer();
    context.turnExecutor().execute(inProject, "Сделай, как в @notes.md");
    callsReviewer();

    // Act
    context.turnExecutor().executeSkill(inProject, "check", "всё");

    // Assert
    assertThat(context.chatModel.requests().getFirst().messages().getLast().content())
        .contains("Ask reviewer");
    assertThat(context.subAgents.started()).isEmpty();
    assertThat(context.output.toolResults()).hasSize(2)
        .allSatisfy(result -> assertThat(result.output()).contains("rejected"));
  }

  @Test
  void execute_AutostartOfTheSession_StartsTheAgentOfAChatWithoutAQuestion() {
    // Arrange
    session.setMode(SessionMode.CHAT);
    session.setAgentAutostart(true);
    callsReviewer();

    // Act
    context.turnExecutor().execute(session, "Проверь");

    // Assert
    assertThat(context.subAgents.started()).hasSize(1);
    assertThat(context.prompt.questions()).isEmpty();
    assertThat(context.sessionSettings.agentAutostart(session.getSessionId())).contains(true);
  }

  private void callsReviewer() {
    context.prompt = FakeConsolePrompt.answering("2", "");
    context.chatModel.thenCall(new ToolCall("a1", "agent_run", "reviewer: check"))
        .thenAnswer(new ChatChunk.Content("Готово"));
  }

  @Test
  void execute_PlanRejected_SessionStaysInPlanMode() {
    // Arrange
    context.prompt = FakeConsolePrompt.answering("3", "добавь тесты");
    context.chatModel.thenCall(PLAN).thenAnswer(new ChatChunk.Content("Хорошо"));

    // Act
    context.turnExecutor().execute(session, "Создай файл");

    // Assert
    assertThat(session.getMode()).isEqualTo(SessionMode.PLAN);
    assertThat(context.output.toolResults().getFirst().output()).endsWith("добавь тесты");
  }
}
