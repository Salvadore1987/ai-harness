package dev.localllm.harness.infrastructure.in.rpc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

import dev.localllm.harness.application.fixture.WorkflowFixtures;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.TranscriptEntry;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code agent.*} methods over the real application services and in-memory ports.
 */
class RpcAgentMethodsTest {

  private static final String REVIEWER = "{\"name\":\"reviewer\",\"description\":\"Ревьюер\","
      + "\"provider\":\"ollama\",\"model\":\"qwen3.5:27b\",\"thinking\":true,"
      + "\"skills\":[\"java\"],\"systemPrompt\":\"Ты ревьюер.\\n\","
      + "\"permissionMode\":\"acceptEdits\",\"memory\":\"user\","
      + "\"extra\":{\"color\":\"blue\",\"tools\":null}}";

  @TempDir
  Path project;

  private final RpcTestContext context = new RpcTestContext().initialized();

  @Test
  void saveGetListDelete_Agent_KeepTheShapeOfTheFile() {
    // Act
    JsonNode saved = context.result("agent.save", save(REVIEWER, null));
    JsonNode got = context.result("agent.get", params("\"name\":\"reviewer\""));
    JsonNode listed = context.result("agent.list", params(null));
    JsonNode conflict = context.error("agent.save", save(REVIEWER, "stale"));
    JsonNode deleted = context.result(
        "agent.delete", params("\"name\":\"reviewer\",\"scope\":\"project\""));
    JsonNode gone = context.error("agent.get", params("\"name\":\"reviewer\""));

    // Assert
    assertThat(got.path("definition")).isEqualTo(context.jsonMapper.readTree(REVIEWER));
    assertThat(got.path("scope").asString()).isEqualTo("project");
    assertThat(got.path("revision").asString()).isEqualTo(saved.path("revision").asString());
    assertThat(saved.path("problems")).anySatisfy(problem -> {
      assertThat(problem.path("kind").asString()).isEqualTo("unknown_skill");
      assertThat(problem.path("detail").asString()).isEqualTo("java");
      assertThat(problem.path("message").asString()).isEqualTo("нет такого скилла (java)");
    });
    assertThat(listed.path("agents")).singleElement().satisfies(agent -> {
      assertThat(agent.path("name").asString()).isEqualTo("reviewer");
      assertThat(agent.path("description").asString()).isEqualTo("Ревьюер");
      assertThat(agent.path("overridden").asBoolean()).isFalse();
      assertThat(agent.path("problems").asInt()).isEqualTo(1);
    });
    assertThat(conflict.path("code").asInt()).isEqualTo(200_023);
    assertThat(deleted.path("deleted").asBoolean()).isTrue();
    assertThat(gone.path("code").asInt()).isEqualTo(300_017);
    assertThat(gone.path("message").asString()).isEqualTo("Нет агента с таким именем");
  }

  @Test
  void validate_EmptyDraft_ReportsTheMissingFields() {
    // Act
    JsonNode result = context.result("agent.validate", params("\"definition\":{}"));

    // Assert
    assertThat(result.path("problems").findValuesAsString("kind"))
        .contains("invalid_name", "field_required");
  }

  @ParameterizedTest
  @ValueSource(strings = {"\"permissionMode\":\"dontAsk\"", "\"memory\":\"local\""})
  void validate_UnknownValue_IsInvalidParams(String field) {
    // Act
    JsonNode error = context.error("agent.validate", params("\"definition\":{" + field + "}"));

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
  }

  @Test
  void save_WithoutScope_IsInvalidParams() {
    // Act
    JsonNode error = context.error("agent.save", params("\"definition\":" + REVIEWER));

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
    assertThat(context.agents.list(project)).isEmpty();
  }

  @Test
  void importPreview_FileOfClaudeCode_AsksForTheModelAndNamesTheTakenScope()
      throws IOException {
    // Arrange
    JsonNode saved = context.result("agent.save", save(REVIEWER, null));
    Files.writeString(project.resolve("in.md"),
        "---\nname: reviewer\ndescription: d\nmodel: inherit\n---\nРоль\n",
        StandardCharsets.UTF_8);
    Files.writeString(project.resolve("notes.md"), "Просто текст\n", StandardCharsets.UTF_8);

    // Act
    JsonNode preview = context.result("agent.import.preview", params("\"path\":\"in.md\""));
    JsonNode notAnAgent =
        context.error("agent.import.preview", params("\"path\":\"notes.md\""));

    // Assert
    assertThat(preview.path("definition").path("model").asString()).isEmpty();
    assertThat(preview.path("definition").path("systemPrompt").asString()).isEqualTo("Роль\n");
    assertThat(preview.path("problems")).isNotEmpty();
    assertThat(preview.path("taken")).singleElement().satisfies(taken -> {
      assertThat(taken.path("scope").asString()).isEqualTo("project");
      assertThat(taken.path("revision").asString())
          .isEqualTo(saved.path("revision").asString());
    });
    assertThat(notAnAgent.path("code").asInt()).isEqualTo(200_027);
  }

  @Test
  void doc_WithAndWithoutAPath_ReturnsTheTextAndReplacesTheFile() throws IOException {
    // Arrange
    context.result("agent.save", save(REVIEWER, null));
    Path file = Files.writeString(project.resolve("agents.md"), "old", StandardCharsets.UTF_8);

    // Act
    JsonNode text = context.result("agent.doc", params(null));
    JsonNode written = context.result("agent.doc", params("\"path\":\"agents.md\""));

    // Assert
    assertThat(text.path("markdown").asString()).contains("reviewer", "Ты ревьюер.");
    assertThat(text.path("path").isNull()).isTrue();
    assertThat(written.path("path").asString()).isEqualTo(file.toString());
    assertThat(file).hasContent(written.path("markdown").asString());
  }

  @Test
  void parallelSet_InAndOutOfRange_ChangesTheLimitOrRefuses() {
    // Act
    JsonNode set = context.result("agent.parallel.set", "{\"maxParallel\":2}");
    JsonNode zero = context.error("agent.parallel.set", "{\"maxParallel\":0}");
    JsonNode many = context.error("agent.parallel.set", "{\"maxParallel\":17}");

    // Assert
    assertThat(set.path("maxParallel").asInt()).isEqualTo(2);
    assertThat(zero.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
    assertThat(many.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
    assertThat(context.agentLimit.get()).isEqualTo(2);
  }

  @Test
  void autostart_StartAndToggle_BecomesTheDefaultOfTheConnectionAndOfTheSession() {
    // Act
    JsonNode first = context.result("session.start", params(null));
    JsonNode second = context.result("session.start", params("\"agentAutostart\":true"));
    JsonNode toggled = context.result("agent.autostart.toggle", "{\"enabled\":false}");
    boolean ofSession = context.connection.withState(state -> state.isAgentAutostart());
    JsonNode third = context.result("session.start", params(null));

    // Assert
    assertThat(first.path("agentAutostart").asBoolean()).isFalse();
    assertThat(second.path("agentAutostart").asBoolean()).isTrue();
    assertThat(toggled.path("enabled").asBoolean()).isFalse();
    assertThat(ofSession).isFalse();
    assertThat(third.path("agentAutostart").asBoolean()).isTrue();
  }

  @Test
  void agentHistory_RecordedAndUnknownCall_ReturnsTheMessagesOrNone() {
    // Arrange
    SessionId chat = SessionId.newId();
    context.agentRecords.add(chat, "a1",
        new TranscriptEntry.Message(new ChatMessage(Role.USER, "Проверь")));

    // Act
    JsonNode known = context.result("session.agentHistory",
        "{\"sessionId\":\"" + chat + "\",\"subagentId\":\"a1\"}");
    JsonNode unknown = context.result("session.agentHistory",
        "{\"sessionId\":\"" + chat + "\",\"subagentId\":\"a2\"}");

    // Assert
    assertThat(known.path("messages")).singleElement().satisfies(message ->
        assertThat(message.path("content").asString()).isEqualTo("Проверь"));
    assertThat(unknown.path("messages")).isEmpty();
  }

  @Test
  void memoryList_EntryOfAnAgent_IsNamedAndHiddenFromAnOlderClient() {
    // Arrange
    Instant now = Instant.parse("2026-12-24T10:00:00Z");
    context.memory.save(new MemoryEntry(MemoryId.newId(), MemoryScope.GLOBAL, null, "факт",
        now, now, "reviewer"));

    // Act
    JsonNode listed = context.result("memory.list", null);
    context.connection.markInitialized("4.1");
    JsonNode older = context.result("memory.list", null);

    // Assert
    assertThat(listed.path("entries")).singleElement().satisfies(entry ->
        assertThat(entry.path("agent").asString()).isEqualTo("reviewer"));
    assertThat(older.path("entries")).isEmpty();
  }

  @Test
  void workflowValidate_WithTheDirectory_SeesTheAgentsOfTheProject() {
    // Arrange
    context.agents.save(WorkflowFixtures.agentDefinition("reviewer", null), project, null);
    String definition = "\"definition\":{\"name\":\"w\",\"start\":\"a\",\"nodes\":{\"a\":{"
        + "\"type\":\"agent\",\"agent\":\"reviewer\",\"prompt\":\"{{input}}\","
        + "\"outcomes\":{\"done\":[\"end\"]}}}}";

    // Act
    JsonNode global = context.result("workflow.validate", "{" + definition + "}");
    JsonNode own = context.result("workflow.validate", params(definition));

    // Assert
    assertThat(global.path("problems").findValuesAsString("kind")).contains("unknown_agent");
    assertThat(own.path("problems").findValuesAsString("kind")).doesNotContain("unknown_agent");
  }

  private String save(String definition, String revision) {
    return params("\"scope\":\"project\",\"definition\":" + definition
        + (revision == null ? "" : ",\"revision\":\"" + revision + "\""));
  }

  private String params(String others) {
    return "{\"cwd\":" + context.json(project) + (others == null ? "" : "," + others) + "}";
  }
}
