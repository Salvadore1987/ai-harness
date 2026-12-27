package dev.localllm.harness.infrastructure.in.rpc;

import java.io.IOException;
import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

import dev.localllm.harness.application.exception.LlmUnavailableException;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ToolCall;

import static org.assertj.core.api.Assertions.assertThat;

class RpcTurnMethodsTest {

  @TempDir
  Path project;

  private final RpcTestContext context = new RpcTestContext().initialized();

  @Test
  void send_ChatTurn_AnswersTurnIdThenStreamsThinkingContentAndComplete() {
    // Arrange
    start();
    context.chatModel.respondWith(new ChatChunk.Thinking("хм"), new ChatChunk.Content("При"),
        new ChatChunk.Content("вет"));

    // Act
    String turnId = context.result("turn.send", "{\"text\":\"Привет\"}")
        .path("turnId").asString();
    JsonNode complete = context.await("turn.complete");

    // Assert
    assertThat(turnId).hasSize(36);
    assertThat(context.notifications()).extracting(message -> message.path("method").asString())
        .containsExactly("turn.thinking", "turn.content", "turn.content", "turn.complete");
    assertThat(context.notifications()).allSatisfy(message -> {
      assertThat(message.has("id")).isFalse();
      assertThat(message.path("params").path("turnId").asString()).isEqualTo(turnId);
    });
    assertThat(context.notifications("turn.content"))
        .extracting(params -> params.path("text").asString()).containsExactly("При", "вет");
    assertThat(complete.path("status").asString()).isEqualTo("completed");
    assertThat(complete.path("promptTokens").asInt()).isEqualTo(12);
    assertThat(complete.path("completionTokens").asInt()).isEqualTo(34);
    assertThat(complete.path("durationMs").asLong()).isEqualTo(250L);
  }

  @Test
  void send_WithMentions_AttachesFileAndWarnsAboutMissingOne() throws IOException {
    // Arrange
    Files.writeString(project.resolve("README.md"), "# Harness", StandardCharsets.UTF_8);
    start();
    context.chatModel.respondWith(new ChatChunk.Content("ok"));

    // Act
    context.result("turn.send", "{\"text\":\"Объясни @README.md и @nope.md\"}");
    context.await("turn.complete");

    // Assert
    List<ChatMessage> messages = context.chatModel.requests().getFirst().messages();
    assertThat(messages.getLast().content()).contains("# Harness");
    assertThat(context.notifications("log")).singleElement().satisfies(log -> {
      assertThat(log.path("level").asString()).isEqualTo("warn");
      assertThat(log.path("message").asString()).contains("nope.md");
    });
  }

  @Test
  void send_WithFiles_AttachesThemAndRefusesTheTurnWhenOneIsMissing() throws IOException {
    // Arrange
    Path outside = Files.createTempFile("harness-notes", ".md");
    Files.writeString(outside, "# Заметки", StandardCharsets.UTF_8);
    start();
    context.chatModel.respondWith(new ChatChunk.Content("ok"));

    // Act
    JsonNode refused = context.error("turn.send",
        "{\"text\":\"Объясни\",\"files\":[\"" + outside + "\",\"/nope/gone.md\"]}");
    context.result("turn.send", "{\"text\":\"Объясни\",\"files\":[\"" + outside + "\"]}");
    context.await("turn.complete");
    Files.delete(outside);

    // Assert
    assertThat(refused.path("message").asString()).contains("gone.md: файл не найден");
    assertThat(context.chatModel.requests()).hasSize(1);
    assertThat(context.chatModel.requests().getFirst().messages().getLast().content())
        .isEqualTo("Объясни\n\n<file path=\"" + outside.getFileName() + "\">\n# Заметки\n</file>");
  }

  @Test
  void send_AgentTurn_ReportsToolCallAndResult() {
    // Arrange
    start();
    context.result("mode.set", "{\"mode\":\"agent\"}");
    context.chatModel.thenCall(new ToolCall("call-1", "read_file", "{\"path\":\"a.txt\"}"))
        .thenAnswer(new ChatChunk.Content("готово"));

    // Act
    context.result("turn.send", "{\"text\":\"прочитай a.txt\"}");
    JsonNode complete = context.await("turn.complete");

    // Assert
    assertThat(complete.path("status").asString()).isEqualTo("completed");
    assertThat(context.notifications("turn.toolCall")).singleElement().satisfies(call -> {
      assertThat(call.path("callId").asString()).isEqualTo("call-1");
      assertThat(call.path("name").asString()).isEqualTo("read_file");
      assertThat(call.path("arguments").asString()).isEqualTo("{\"path\":\"a.txt\"}");
    });
    assertThat(context.notifications("turn.toolResult")).singleElement().satisfies(result -> {
      assertThat(result.path("callId").asString()).isEqualTo("call-1");
      assertThat(result.path("ok").asBoolean()).isTrue();
      assertThat(result.path("output").asString()).startsWith("read_file ");
      assertThat(result.path("durationMs").asLong()).isEqualTo(5L);
      assertThat(result.has("diff")).isFalse();
    });
  }

  @Test
  void send_ProviderUnreachable_ReportsTurnErrorWithoutComplete() {
    // Arrange
    start();
    context.chatModel.failWith(new LlmUnavailableException(
        ProviderId.OLLAMA, ProviderKind.OLLAMA, "http://localhost:11434", new ConnectException("refused")));

    // Act
    String turnId = context.result("turn.send", "{\"text\":\"Привет\"}")
        .path("turnId").asString();
    JsonNode error = context.await("turn.error");
    boolean idle = context.connection.activeTurnId() == null;

    // Assert
    assertThat(error.path("turnId").asString()).isEqualTo(turnId);
    assertThat(error.path("code").asInt()).isEqualTo(500_001);
    assertThat(error.path("message").asString()).isNotBlank();
    assertThat(idle).as("turn released before turn.error").isTrue();
    assertThat(context.notifications("turn.complete")).isEmpty();
    assertThat(context.result("mode.set", "{\"mode\":\"plan\"}").path("mode").asString())
        .isEqualTo("plan");
  }

  @Test
  void runningTurn_RefusesChangesAllowsReadsAndCancelsOnRequest() throws InterruptedException {
    // Arrange
    CountDownLatch release = blockTools();
    start();
    context.result("mode.set", "{\"mode\":\"agent\"}");
    context.chatModel.thenCall(new ToolCall("call-1", "glob", "{}"))
        .thenAnswer(new ChatChunk.Content("не должен прийти"));
    String turnId = context.result("turn.send", "{\"text\":\"найди файлы\"}")
        .path("turnId").asString();
    context.await("turn.toolCall");

    // Act
    JsonNode secondTurn = context.error("turn.send", "{\"text\":\"ещё\"}");
    JsonNode modeChange = context.error("mode.set", "{\"mode\":\"chat\"}");
    JsonNode newSession =
        context.error("session.start", "{\"cwd\":" + context.json(project) + "}");
    JsonNode usage = context.result("context.usage", null);
    JsonNode wrongTurn = context.result("turn.cancel", "{\"turnId\":\"other\"}");
    JsonNode cancel = context.result("turn.cancel", "{\"turnId\":\"" + turnId + "\"}");
    release.countDown();
    JsonNode complete = context.await("turn.complete");
    boolean idle = context.connection.activeTurnId() == null;

    // Assert
    assertThat(List.of(secondTurn, modeChange, newSession)).allSatisfy(error -> {
      assertThat(error.path("code").asInt()).isEqualTo(200_002);
      assertThat(error.path("message").asString()).startsWith("Ход уже выполняется");
    });
    assertThat(usage.has("usedTokens")).isTrue();
    assertThat(wrongTurn.path("cancelled").asBoolean()).isFalse();
    assertThat(cancel.path("cancelled").asBoolean()).isTrue();
    assertThat(complete.path("status").asString()).isEqualTo("cancelled");
    assertThat(idle).as("turn released before turn.complete").isTrue();
    assertThat(context.chatModel.cancelCount()).isEqualTo(1);
    assertThat(context.result("turn.cancel", "{\"turnId\":\"" + turnId + "\"}")
        .path("cancelled").asBoolean()).isFalse();
  }

  @Test
  void shutdown_DuringTurn_CancelsAndWaitsForIt() throws Exception {
    // Arrange
    CountDownLatch release = blockTools();
    start();
    context.result("mode.set", "{\"mode\":\"agent\"}");
    context.chatModel.thenCall(new ToolCall("call-1", "glob", "{}"));
    context.result("turn.send", "{\"text\":\"найди файлы\"}");
    context.await("turn.toolCall");

    // Act
    CompletableFuture<JsonNode> shutdown =
        CompletableFuture.supplyAsync(() -> context.result("shutdown", null));
    LockSupport.parkNanos(50_000_000L);
    boolean finishedWhileToolRuns = shutdown.isDone();
    release.countDown();
    JsonNode result = shutdown.get(5, TimeUnit.SECONDS);

    // Assert
    assertThat(finishedWhileToolRuns).isFalse();
    assertThat(result.isEmpty()).isTrue();
    assertThat(context.notifications("turn.complete")).singleElement()
        .satisfies(complete -> assertThat(complete.path("status").asString())
            .isEqualTo("cancelled"));
    assertThat(context.connection.activeTurnId()).isNull();
  }

  @Test
  void send_BeforeSessionOrWithoutText_IsRefused() {
    // Act
    JsonNode noSession = context.error("turn.send", "{\"text\":\"Привет\"}");
    start();
    JsonNode noText = context.error("turn.send", "{}");

    // Assert
    assertThat(noSession.path("code").asInt()).isEqualTo(300_003);
    assertThat(noText.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
    assertThat(context.connection.activeTurnId()).isNull();
  }

  @Test
  void send_WithSkill_SendsCallFollowedByInstructions() {
    // Arrange
    start();
    context.skills.project(project.toAbsolutePath().normalize(), "review", "Review a change",
        "Проверь тесты");
    context.chatModel.respondWith(new ChatChunk.Content("Готово"));

    // Act
    context.result("turn.send", "{\"text\":\"последний коммит\",\"skill\":\"review\"}");
    context.await("turn.complete");

    // Assert
    assertThat(context.chatModel.requests().getFirst().messages().getLast().content())
        .startsWith("/review последний коммит\n\nFollow the skill \"review\"")
        .endsWith("Проверь тесты");
  }

  @Test
  void send_UnknownSkill_IsRefusedWithoutTurn() {
    // Arrange
    start();

    // Act
    JsonNode error = context.error("turn.send", "{\"skill\":\"deploy\"}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(300_008);
    assertThat(error.path("message").asString()).isEqualTo("Такого skill нет");
    assertThat(context.connection.activeTurnId()).isNull();
    assertThat(context.chatModel.requests()).isEmpty();
  }

  private CountDownLatch blockTools() {
    CountDownLatch release = new CountDownLatch(1);
    context.tools.onExecute(() -> {
      try {
        release.await(5, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    });
    return release;
  }

  @Test
  void projectInit_ModelWithTools_RunsAgentTurn() {
    // Arrange
    start();
    context.chatModel.respondWith(new ChatChunk.Content("Записал INIT.md"));

    // Act
    JsonNode result = context.result("project.init", null);
    JsonNode complete = context.await("turn.complete");

    // Assert
    assertThat(result.path("outcome").asString()).isEqualTo("agent_turn");
    assertThat(result.path("path").asString()).isEqualTo(project.resolve("INIT.md").toString());
    assertThat(complete.path("turnId").asString()).isEqualTo(result.path("turnId").asString());
    assertThat(context.chatModel.requests().getFirst().tools()).isNotEmpty();
    assertThat(context.chatModel.requests().getFirst().messages().getLast().content())
        .startsWith("/init — study this project");
  }

  @Test
  void projectInit_ModelWithoutTools_CreatesTemplateWithoutTurn() {
    // Arrange
    start();
    context.result("model.switch", "{\"model\":\"codellama:7b-instruct\"}");

    // Act
    JsonNode result = context.result("project.init", null);

    // Assert
    assertThat(result.path("outcome").asString()).isEqualTo("template_created");
    assertThat(result.path("turnId").isNull()).isTrue();
    assertThat(context.instructions.written()).containsKey(project.resolve("INIT.md"));
    assertThat(context.chatModel.requests()).isEmpty();
  }

  @Test
  void projectInit_BeforeSessionStart_IsRefused() {
    // Act
    JsonNode error = context.error("project.init", null);

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(300_003);
  }

  private void start() {
    context.result("session.start", "{\"cwd\":" + context.json(project) + "}");
  }
}
