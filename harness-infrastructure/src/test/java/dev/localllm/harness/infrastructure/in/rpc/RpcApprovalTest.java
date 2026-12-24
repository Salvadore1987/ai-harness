package dev.localllm.harness.infrastructure.in.rpc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

import dev.localllm.harness.application.fixture.WorkflowFixtures;
import dev.localllm.harness.application.model.AgentFile;
import dev.localllm.harness.application.model.ApprovalReason;
import dev.localllm.harness.application.model.ApprovalRequest;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.port.out.ApprovalPort;

import static org.assertj.core.api.Assertions.assertThat;

/** Questions about tool calls: {@code approval.requested} and {@code approval.respond}. */
class RpcApprovalTest {

  private static final String MCP_TOOL = "mcp__fs__list_directory";

  private final RpcTestContext context = new RpcTestContext().initialized();

  @TempDir
  private Path project;

  @BeforeEach
  void start() {
    context.result("session.start", "{\"cwd\":" + context.json(project) + "}");
  }

  @Test
  void respond_Allow_RunsTheCall() {
    // Arrange
    JsonNode question = askAbout(new ToolCall("call-1", MCP_TOOL, "{\"dir\":\"src\"}"));

    // Act
    JsonNode answer = respond(question, "allow", null);
    JsonNode complete = context.await("turn.complete");

    // Assert
    assertThat(question.path("turnId").asString()).isEqualTo(complete.path("turnId").asString());
    assertThat(question.path("name").asString()).isEqualTo(MCP_TOOL);
    assertThat(question.path("arguments").asString()).isEqualTo("{\"dir\":\"src\"}");
    assertThat(question.path("reason").asString()).isEqualTo("mode");
    assertThat(question.path("alwaysRule").asString()).isEqualTo(MCP_TOOL);
    assertThat(question.has("diff")).isFalse();
    assertThat(answer.path("accepted").asBoolean()).isTrue();
    assertThat(context.tools.executed()).hasSize(1);
    assertThat(context.notifications("session.modeChanged")).isEmpty();
  }

  @Test
  void agentRun_AgentTheModelChose_StartsAfterConsent() {
    // Arrange
    callsReviewer("Проверь");
    JsonNode question = context.await("approval.requested");
    int startedBefore = context.subAgents.started().size();

    // Act
    respond(question, "allow", null);
    context.await("turn.complete");

    // Assert
    assertThat(question.path("reason").asString()).isEqualTo("agent_run");
    assertThat(question.has("alwaysRule")).isFalse();
    assertThat(startedBefore).isZero();
    assertThat(context.subAgents.started()).hasSize(1);
  }

  @Test
  void agentRun_AgentNamedByTheUser_StartsWithoutAQuestion() {
    // Act
    callsReviewer("Пусть reviewer проверит");
    context.await("turn.complete");

    // Assert
    assertThat(context.notifications("approval.requested")).isEmpty();
    assertThat(context.subAgents.started()).hasSize(1);
  }

  private void callsReviewer(String text) {
    context.agents.save(WorkflowFixtures.agentDefinition("reviewer", null), null, null);
    context.chatModel.thenCall(new ToolCall("a1", "agent_run", "reviewer: check"))
        .thenAnswer(new ChatChunk.Content("ok"));
    context.result("turn.send", "{\"text\":\"" + text + "\"}");
  }

  @Test
  void respond_RejectWithComment_TellsTheModelWhy() {
    // Arrange
    JsonNode question = askAbout(new ToolCall("call-1", MCP_TOOL, "{}"));

    // Act
    respond(question, "reject", "сначала прочитай README");
    context.await("turn.complete");

    // Assert
    assertThat(context.tools.executed()).isEmpty();
    assertThat(context.chatModel.requests().getLast().messages().getLast().content())
        .contains("rejected", "сначала прочитай README");
  }

  @Test
  void respond_AlwaysAllow_DoesNotAskAgain() {
    // Arrange
    context.chatModel
        .thenCall(new ToolCall("call-1", MCP_TOOL, "{}"))
        .thenCall(new ToolCall("call-2", MCP_TOOL, "{\"dir\":\"src\"}"))
        .thenAnswer(new ChatChunk.Content("готово"));
    context.result("turn.send", "{\"text\":\"посмотри папки\"}");

    // Act
    respond(context.await("approval.requested"), "always_allow", null);
    context.await("turn.complete");

    // Assert
    assertThat(context.tools.executed()).hasSize(2);
    assertThat(context.notifications("approval.requested")).hasSize(1);
  }

  @Test
  void respond_PlanToAcceptEdits_MovesTheSessionAndReportsIt() {
    // Arrange
    context.result("mode.set", "{\"mode\":\"plan\"}");
    JsonNode question = askAbout(
        new ToolCall("call-1", ApprovalPort.PRESENT_PLAN_TOOL, "{\"plan\":\"1. Создать\"}"));

    // Act
    respond(question, "always_allow", null);
    context.await("turn.complete");
    JsonNode state = context.result("mode.set", "{\"mode\":\"accept-edits\"}");

    // Assert
    assertThat(question.path("reason").asString()).isEqualTo("plan");
    assertThat(question.has("alwaysRule")).isFalse();
    assertThat(context.notifications("session.modeChanged")).singleElement().satisfies(
        changed -> assertThat(changed.path("mode").asString()).isEqualTo("accept-edits"));
    assertThat(state.path("mode").asString()).isEqualTo("accept-edits");
  }

  @Test
  void respond_PlanToRevise_KeepsThePlanMode() {
    // Arrange
    context.result("mode.set", "{\"mode\":\"plan\"}");
    JsonNode question = askAbout(
        new ToolCall("call-1", ApprovalPort.PRESENT_PLAN_TOOL, "{\"plan\":\"1. Создать\"}"));

    // Act
    respond(question, "reject", "добавь тесты");
    context.await("turn.complete");

    // Assert
    assertThat(context.notifications("session.modeChanged")).isEmpty();
    assertThat(context.connection.<String>withState(state -> state.getMode().label()))
        .isEqualTo("plan");
  }

  @Test
  void cancel_DuringQuestion_ClosesItAndEndsTheTurn() {
    // Arrange
    JsonNode question = askAbout(new ToolCall("call-1", MCP_TOOL, "{}"));

    // Act
    context.result("turn.cancel",
        "{\"turnId\":\"" + question.path("turnId").asString() + "\"}");
    JsonNode complete = context.await("turn.complete");
    JsonNode late = respond(question, "allow", null);

    // Assert
    assertThat(complete.path("status").asString()).isEqualTo("cancelled");
    assertThat(late.path("accepted").asBoolean()).isFalse();
    assertThat(context.tools.executed()).isEmpty();
  }

  @Test
  void shutdown_DuringQuestion_ClosesItAndEndsTheTurn() {
    // Arrange
    askAbout(new ToolCall("call-1", MCP_TOOL, "{}"));

    // Act
    context.result("shutdown", null);

    // Assert
    assertThat(context.notifications("turn.complete")).singleElement().satisfies(
        complete -> assertThat(complete.path("status").asString()).isEqualTo("cancelled"));
    assertThat(context.tools.executed()).isEmpty();
  }

  @Test
  void respond_WrongIdOrAnswer_LeavesTheQuestionOpen() {
    // Arrange
    JsonNode question = askAbout(new ToolCall("call-1", MCP_TOOL, "{}"));
    String id = question.path("approvalId").asString();

    // Act
    JsonNode unknown = context.result("approval.respond",
        "{\"approvalId\":\"other\",\"answer\":\"allow\"}");
    JsonNode badAnswer = context.error("approval.respond",
        "{\"approvalId\":\"" + id + "\",\"answer\":\"yes\"}");
    JsonNode noAnswer = context.error("approval.respond", "{\"approvalId\":\"" + id + "\"}");
    JsonNode accepted = respond(question, "ALLOW", null);

    // Assert
    assertThat(unknown.path("accepted").asBoolean()).isFalse();
    assertThat(badAnswer.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
    assertThat(noAnswer.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
    assertThat(accepted.path("accepted").asBoolean()).isTrue();
    context.await("turn.complete");
  }

  @Test
  void request_EditOfFile_SendsTheDiff() throws Exception {
    // Arrange
    Files.writeString(project.resolve("a.txt"), "old\n", StandardCharsets.UTF_8);
    context.connection.beginTurn("turn-1");

    // Act
    context.approvals.request(new ApprovalRequest(
        SessionId.newId(), project,
        new ToolCall("call-1", "write_file", "{\"path\":\"a.txt\",\"content\":\"new\\n\"}"),
        ApprovalReason.MODE, null, null));

    // Assert
    assertThat(context.await("approval.requested").path("diff").asString())
        .contains("-old", "+new");
  }

  @Test
  void request_WithoutTurn_FailsAtOnce() {
    // Act & Assert
    assertThat(context.approvals.request(new ApprovalRequest(
        SessionId.newId(), project, new ToolCall("call-1", MCP_TOOL, "{}"),
        ApprovalReason.MODE, null, null))).isCompletedExceptionally();
    assertThat(context.notifications()).isEmpty();
  }

  private JsonNode askAbout(ToolCall call) {
    context.chatModel.thenCall(call).thenAnswer(new ChatChunk.Content("готово"));
    context.result("turn.send", "{\"text\":\"сделай\"}");
    return context.await("approval.requested");
  }

  private JsonNode respond(JsonNode question, String answer, String comment) {
    return context.result("approval.respond",
        "{\"approvalId\":\"" + question.path("approvalId").asString() + "\",\"answer\":\""
            + answer + "\"" + (comment == null ? "" : ",\"comment\":\"" + comment + "\"") + "}");
  }

  @Test
  void request_NewAgent_SendsThePathAndTheTextOfTheFile() {
    // Arrange
    Path file = project.resolve(".harness/agents/tester.md");
    context.connection.beginTurn("turn-1");

    // Act
    context.approvals.request(new ApprovalRequest(SessionId.newId(), project,
        new ToolCall("call-1", "agent_create", "{}"), ApprovalReason.AGENT_CREATE, null, null,
        new AgentFile(file, "name: tester\nRole")));

    // Assert
    JsonNode question = context.await("approval.requested");
    assertThat(question.path("reason").asString()).isEqualTo("agent_create");
    assertThat(question.has("alwaysRule")).isFalse();
    assertThat(question.path("diff").asString())
        .startsWith("+++ " + file + "\n@@ ").endsWith("+name: tester\n+Role\n");
  }
}
