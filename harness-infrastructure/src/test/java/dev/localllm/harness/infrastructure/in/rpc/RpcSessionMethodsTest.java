package dev.localllm.harness.infrastructure.in.rpc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.model.ToolCall;

import static org.assertj.core.api.Assertions.assertThat;

class RpcSessionMethodsTest {

  @TempDir
  Path project;

  private final RpcTestContext context = new RpcTestContext().initialized();

  @Test
  void start_WithProjectDirectory_StartsSessionWithDefaultModel() {
    // Act
    JsonNode state = context.result("session.start", "{\"cwd\":" + context.json(project) + "}");

    // Assert
    assertThat(state.path("sessionId").asString()).hasSize(36);
    assertThat(state.path("title").isNull()).isTrue();
    assertThat(state.path("cwd").asString()).isEqualTo(project.toString());
    assertThat(state.path("provider").asString()).isEqualTo("ollama");
    assertThat(state.path("model").asString()).isEqualTo("qwen3.5:27b");
    assertThat(state.path("mode").asString()).isEqualTo("manual");
    assertThat(state.path("thinkingSupported").asBoolean()).isTrue();
    assertThat(state.path("toolsSupported").asBoolean()).isTrue();
    assertThat(state.path("memoryEnabled").asBoolean()).isTrue();
  }

  @Test
  void start_WithMemoryOff_StartsSessionWithoutMemory() {
    // Act
    JsonNode state = context.result("session.start",
        "{\"cwd\":" + context.json(project) + ",\"memory\":false}");

    // Assert
    assertThat(state.path("memoryEnabled").asBoolean()).isFalse();
  }

  @Test
  void start_AfterMemoryOff_KeepsItOffForLaterSessionsWithoutTheFlag() {
    // Arrange
    context.result("session.start", "{\"cwd\":" + context.json(project) + ",\"memory\":false}");

    // Act
    JsonNode state = context.result("session.start", "{\"cwd\":" + context.json(project) + "}");

    // Assert
    assertThat(state.path("memoryEnabled").asBoolean()).isFalse();
  }

  @Test
  void memoryToggle_StoredSession_SwitchesAndStoresIt() {
    // Arrange
    SessionInfo stored = register("stored", "2026-10-29T10:00:00Z", "qwen3.5:27b");
    context.result("session.resume", "{\"cwd\":" + context.json(project) + "}");

    // Act
    JsonNode result = context.result("memory.toggle", "{\"enabled\":false}");

    // Assert
    assertThat(result.path("enabled").asBoolean()).isFalse();
    assertThat(context.sessionSettings.memoryEnabled(stored.sessionId())).contains(false);
  }

  @Test
  void memoryToggle_WithoutEnabled_AnswersInvalidParams() {
    // Arrange
    start();

    // Act
    JsonNode error = context.error("memory.toggle", "{}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(-32602);
  }

  @Test
  void resume_SessionWithMemoryOff_ReturnsMemoryDisabled() {
    // Arrange
    SessionInfo stored = register("stored", "2026-10-29T10:00:00Z", "qwen3.5:27b");
    context.sessionSettings.saveMemoryEnabled(stored.sessionId(), false);

    // Act
    JsonNode state = context.result("session.resume", "{\"cwd\":" + context.json(project) + "}");

    // Assert
    assertThat(state.path("memoryEnabled").asBoolean()).isFalse();
  }

  @Test
  void start_WithAnthropicAndAgentMode_SwitchesProviderModelAndMode() {
    // Arrange
    RpcTestContext anthropic = new RpcTestContext(
        FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.ANTHROPIC).initialized();

    // Act
    JsonNode state = anthropic.result("session.start", "{\"cwd\":" + anthropic.json(project)
        + ",\"provider\":\"Anthropic\",\"mode\":\"agent\"}");

    // Assert
    assertThat(state.path("provider").asString()).isEqualTo("anthropic");
    assertThat(state.path("model").asString()).isEqualTo("claude-opus-5-5");
    assertThat(state.path("mode").asString()).isEqualTo("auto");
  }

  @Test
  void start_AgentModeOnModelWithoutTools_AnswersInvalidParamsAndKeepsNoSession() {
    // Act
    JsonNode error = context.error("session.start", "{\"cwd\":" + context.json(project)
        + ",\"model\":\"codellama:7b-instruct\",\"mode\":\"agent\"}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
    assertThat(error.path("message").asString()).contains("codellama:7b-instruct", "auto");
    assertThat(context.error("context.usage", null).path("code").asInt()).isEqualTo(300_003);
  }

  @Test
  void start_UnknownModel_AnswersModelNotFound() {
    // Act
    JsonNode error = context.error("session.start",
        "{\"cwd\":" + context.json(project) + ",\"model\":\"llama9:1t\"}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(300_001);
    assertThat(error.path("data").path("harnessCode").asString()).isEqualTo("300001");
    assertThat(error.path("message").asString()).contains("ollama pull llama9:1t");
  }

  @Test
  void start_BadDirectories_AnswerInvalidParams() {
    // Act
    JsonNode missing = context.error("session.start", "{}");
    JsonNode relative = context.error("session.start", "{\"cwd\":\"work/project\"}");
    JsonNode absent = context.error("session.start",
        "{\"cwd\":" + context.json(project.resolve("nope")) + "}");

    // Assert
    assertThat(List.of(missing, relative, absent)).allSatisfy(error ->
        assertThat(error.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS));
    assertThat(missing.path("message").asString()).contains("cwd");
    assertThat(relative.path("message").asString()).contains("абсолютным");
    assertThat(absent.path("message").asString()).contains("не найдена");
  }

  @Test
  void resume_WithoutReference_ContinuesLatestSessionWithItsModel() {
    // Arrange
    register("older", "2026-10-28T10:00:00Z", "qwen3.5:27b");
    SessionInfo newer = register("newer", "2026-10-29T10:00:00Z", "codellama:7b-instruct");

    // Act
    JsonNode state = context.result("session.resume", "{\"cwd\":" + context.json(project) + "}");

    // Assert
    assertThat(state.path("sessionId").asString()).isEqualTo(newer.sessionId().toString());
    assertThat(state.path("title").asString()).isEqualTo("newer");
    assertThat(state.path("model").asString()).isEqualTo("codellama:7b-instruct");
    assertThat(state.path("thinkingEnabled").asBoolean()).isFalse();
    assertThat(state.path("toolsSupported").asBoolean()).isFalse();
  }

  @Test
  void resume_AfterAutoMode_StartsAgainInManual() {
    // Arrange
    register("stored", "2026-10-29T10:00:00Z", "qwen3.5:27b");
    context.result("session.start",
        "{\"cwd\":" + context.json(project) + ",\"mode\":\"auto\"}");

    // Act
    JsonNode state = context.result("session.resume", "{\"cwd\":" + context.json(project) + "}");

    // Assert
    assertThat(state.path("mode").asString()).isEqualTo("manual");
  }

  @Test
  void start_InFolderOfChats_StaysInChatMode() throws IOException {
    // Arrange
    Path chats = Files.createDirectories(
        context.properties.chatsDirectory().toAbsolutePath().normalize());
    context.result("session.start", "{\"cwd\":" + context.json(project) + "}");

    // Act
    JsonNode state = context.result("session.start", "{\"cwd\":" + context.json(chats) + "}");
    JsonNode switched =
        context.result("model.switch", "{\"model\":\"qwen3.5:27b\"}");

    // Assert
    assertThat(state.path("mode").asString()).isEqualTo("chat");
    assertThat(switched.path("mode").asString()).isEqualTo("chat");
  }

  @Test
  void resume_UnknownReference_AnswersSessionNotFound() {
    // Act
    JsonNode error = context.error("session.resume",
        "{\"cwd\":" + context.json(project) + ",\"reference\":\"ffff\"}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(300_003);
    assertThat(error.path("message").asString()).startsWith("Сессия не найдена");
  }

  @Test
  void list_ForDirectory_ReturnsSessionsNewestFirstWithIsoTime() {
    // Arrange
    register("older", "2026-10-28T10:00:00Z", "qwen3.5:27b");
    register("newer", "2026-10-29T10:00:00Z", "qwen3.5:27b");

    // Act
    JsonNode result = context.result("session.list", "{\"cwd\":" + context.json(project) + "}");

    // Assert
    JsonNode sessions = result.path("sessions");
    assertThat(sessions).hasSize(2);
    assertThat(sessions.get(0).path("title").asString()).isEqualTo("newer");
    assertThat(sessions.get(0).path("provider").asString()).isEqualTo("ollama");
    assertThat(sessions.get(0).path("createdAt").asString()).isEqualTo("2026-10-29T10:00:00Z");
    assertThat(sessions.get(0).path("messageCount").asInt()).isEqualTo(2);
  }

  @Test
  void history_StoredAgentTurn_ReturnsMessagesWithWireRoles() {
    // Arrange
    SessionId id = register("agent", "2026-10-29T10:00:00Z", "qwen3.5:27b").sessionId();
    context.conversation.append(id, new ChatMessage(Role.USER, "Прочитай README"));
    context.conversation.append(id, ChatMessage.assistant("",
        List.of(new ToolCall("call-1", "read_file", "{\"path\":\"README.md\"}"))));
    context.conversation.append(id,
        new ChatMessage(Role.TOOL_RESULT, "# Harness", List.of(), "call-1", "read_file"));

    // Act
    JsonNode result = context.result("session.history", "{\"sessionId\":\"" + id + "\"}");

    // Assert
    JsonNode messages = result.path("messages");
    assertThat(messages).hasSize(3);
    assertThat(messages.get(0).path("role").asString()).isEqualTo("user");
    assertThat(messages.get(0).path("toolCallId").isNull()).isTrue();
    JsonNode call = messages.get(1).path("toolCalls").get(0);
    assertThat(call.path("callId").asString()).isEqualTo("call-1");
    assertThat(call.path("arguments").asString()).isEqualTo("{\"path\":\"README.md\"}");
    assertThat(messages.get(2).path("role").asString()).isEqualTo("tool_result");
    assertThat(messages.get(2).path("toolName").asString()).isEqualTo("read_file");
  }

  @Test
  void history_IdThatIsNotUuid_AnswersInvalidParams() {
    // Act
    JsonNode error = context.error("session.history", "{\"sessionId\":\"0193\"}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
  }

  @Test
  void purge_WithCurrentSession_DeletesOthersOfDirectory() {
    // Arrange
    register("older", "2026-10-28T10:00:00Z", "qwen3.5:27b");
    SessionInfo current = register("current", "2026-10-29T10:00:00Z", "qwen3.5:27b");
    context.result("session.resume", "{\"cwd\":" + context.json(project) + "}");

    // Act
    JsonNode result = context.result("session.purge", "{\"cwd\":" + context.json(project) + "}");

    // Assert
    assertThat(result.path("deletedCount").asInt()).isEqualTo(1);
    assertThat(context.catalog.list(project)).extracting(SessionInfo::sessionId)
        .containsExactly(current.sessionId());
  }

  @Test
  void delete_OtherSession_DeletesOnlyIt() {
    // Arrange
    SessionInfo older = register("older", "2026-10-28T10:00:00Z", "qwen3.5:27b");
    SessionInfo current = register("current", "2026-10-29T10:00:00Z", "qwen3.5:27b");
    context.result("session.resume", "{\"cwd\":" + context.json(project) + "}");

    // Act
    JsonNode result = context.result(
        "session.delete", "{\"sessionId\":\"" + older.sessionId() + "\"}");

    // Assert
    assertThat(result.path("sessionId").asString()).isEqualTo(older.sessionId().toString());
    assertThat(context.catalog.list(project)).extracting(SessionInfo::sessionId)
        .containsExactly(current.sessionId());
  }

  @Test
  void delete_WithoutStartedSession_DeletesStoredSession() {
    // Arrange
    SessionInfo stored = register("stored", "2026-10-28T10:00:00Z", "qwen3.5:27b");

    // Act
    context.result("session.delete", "{\"sessionId\":\"" + stored.sessionId() + "\"}");

    // Assert
    assertThat(context.catalog.list(project)).isEmpty();
  }

  @Test
  void delete_CurrentSession_AnswersActiveSessionDeletionAndKeepsIt() {
    // Arrange
    SessionInfo current = register("current", "2026-10-29T10:00:00Z", "qwen3.5:27b");
    context.result("session.resume", "{\"cwd\":" + context.json(project) + "}");

    // Act
    JsonNode error = context.error(
        "session.delete", "{\"sessionId\":\"" + current.sessionId() + "\"}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(300_006);
    assertThat(error.path("message").asString()).startsWith("Текущую сессию удалить нельзя");
    assertThat(context.catalog.find(current.sessionId())).isPresent();
  }

  @Test
  void delete_UnknownOrMalformedId_AnswersNotFoundAndInvalidParams() {
    // Act
    JsonNode unknown = context.error(
        "session.delete", "{\"sessionId\":\"" + SessionId.newId() + "\"}");
    JsonNode malformed = context.error("session.delete", "{\"sessionId\":\"0193\"}");
    JsonNode missing = context.error("session.delete", "{}");

    // Assert
    assertThat(unknown.path("code").asInt()).isEqualTo(300_003);
    assertThat(malformed.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
    assertThat(missing.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
  }

  @Test
  void sessionMethods_BeforeSessionStart_AnswerNoActiveSession() {
    // Act
    List<JsonNode> errors = List.of(
        context.error("session.compact", null),
        context.error("context.usage", null),
        context.error("answer.save", "{\"path\":\"a.md\"}"),
        context.error("model.switch", "{\"model\":\"qwen3.5:27b\"}"),
        context.error("mode.set", "{\"mode\":\"agent\"}"),
        context.error("thinking.toggle", "{\"enabled\":false}"),
        context.error("provider.switch", "{\"provider\":\"anthropic\"}"));

    // Assert
    assertThat(errors).allSatisfy(error -> {
      assertThat(error.path("code").asInt()).isEqualTo(300_003);
      assertThat(error.path("data").path("harnessCode").asString()).isEqualTo("300003");
      assertThat(error.path("message").asString()).startsWith("Сессия не начата");
    });
  }

  @Test
  void compactAndContextUsage_ShortSession_ReportNothingToCompactAndUsage() {
    // Arrange
    start();

    // Act
    JsonNode compaction = context.result("session.compact", null);
    JsonNode usage = context.result("context.usage", null);

    // Assert
    assertThat(compaction.path("compacted").asBoolean()).isFalse();
    assertThat(compaction.has("tokensBefore")).isTrue();
    assertThat(usage.path("budgetTokens").asInt()).isPositive();
    assertThat(usage.path("sections").findValuesAsString("kind"))
        .containsExactly("base", "memory", "history");
    assertThat(usage.path("sections").get(2).path("tokens").asInt()).isZero();
  }

  @Test
  void answerSave_AfterAnswer_WritesFileOfSessionDirectory() {
    // Arrange
    SessionId id = new SessionId(UUID.fromString(start().path("sessionId").asString()));
    context.conversation.append(id, new ChatMessage(Role.USER, "Вопрос"));
    context.conversation.append(id, ChatMessage.assistant("Ответ", List.of()));

    // Act
    JsonNode result = context.result("answer.save", "{\"path\":\"answer.md\"}");

    // Assert
    assertThat(result.path("file").asString()).isEqualTo(project.resolve("answer.md").toString());
    assertThat(result.path("characters").asInt()).isPositive();
    assertThat(context.answerFiles.files()).containsKey(project.resolve("answer.md"));
  }

  @Test
  void answerSave_WithoutAnswer_AnswersNothingToSave() {
    // Arrange
    start();

    // Act
    JsonNode error = context.error("answer.save", "{\"path\":\"answer.md\"}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(300_004);
  }

  @Test
  void sessionExport_CurrentSessionWithoutPath_ReturnsMarkdownWithoutFile() {
    // Arrange
    SessionId id = new SessionId(UUID.fromString(start().path("sessionId").asString()));
    context.catalog.register(new SessionInfo(id, project, ProviderId.OLLAMA, "qwen3.5:27b",
        "Вопрос", Instant.parse("2026-12-18T10:00:00Z"), 2));
    context.conversation.append(id, new ChatMessage(Role.USER, "Вопрос"));
    context.conversation.append(id, ChatMessage.assistant("Ответ", List.of()));

    // Act
    JsonNode result = context.result("session.export", "{}");

    // Assert
    assertThat(result.path("markdown").asString())
        .startsWith("# Вопрос\n")
        .contains("## Ассистент\n\nОтвет\n");
    assertThat(result.path("path").isNull()).isTrue();
    assertThat(context.answerFiles.files()).isEmpty();
  }

  @Test
  void sessionExport_StoredSessionWithPath_WritesFileInItsDirectory() {
    // Arrange
    SessionInfo stored = register("Прошлая работа", "2026-12-17T10:00:00Z", "qwen3.5:27b");
    context.conversation.append(stored.sessionId(), new ChatMessage(Role.USER, "Прошлая работа"));

    // Act
    JsonNode result = context.result("session.export",
        "{\"sessionId\":\"" + stored.sessionId() + "\",\"path\":\"old.md\"}");

    // Assert
    assertThat(result.path("path").asString()).isEqualTo(project.resolve("old.md").toString());
    assertThat(context.answerFiles.files()).containsKey(project.resolve("old.md"));
  }

  @Test
  void sessionExport_SessionWithoutMessages_AnswersNothingToExport() {
    // Arrange
    start();

    // Act
    JsonNode error = context.error("session.export", "{}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(300_009);
    assertThat(error.path("message").asString()).startsWith("Экспортировать нечего");
  }

  @Test
  void contextUsage_WithProjectRules_ReportsSectionsAndRulesFiles() {
    // Arrange
    context.instructions.withProject(project, "Тесты: ./gradlew test");
    start();

    // Act
    JsonNode usage = context.result("context.usage", null);

    // Assert
    assertThat(usage.path("sections").findValuesAsString("kind"))
        .contains("instructions", "history");
    JsonNode file = usage.path("instructions").get(0);
    assertThat(file.path("scope").asString()).isEqualTo("project");
    assertThat(file.path("path").asString()).isEqualTo(project.resolve("INIT.md").toString());
    assertThat(file.path("chars").asInt()).isEqualTo(21);
    assertThat(file.path("truncated").asBoolean()).isFalse();
  }

  private JsonNode start() {
    return context.result("session.start", "{\"cwd\":" + context.json(project) + "}");
  }

  private SessionInfo register(String title, String createdAt, String model) {
    SessionInfo info = new SessionInfo(SessionId.newId(), project, ProviderId.OLLAMA, model,
        title, Instant.parse(createdAt), 2);
    context.catalog.register(info);
    return info;
  }
}
