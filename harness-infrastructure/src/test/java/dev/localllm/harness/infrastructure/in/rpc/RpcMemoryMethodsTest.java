package dev.localllm.harness.infrastructure.in.rpc;

import java.nio.file.Path;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.model.MemoryScope;

import static org.assertj.core.api.Assertions.assertThat;

class RpcMemoryMethodsTest {

  @TempDir
  Path project;

  @TempDir
  Path other;

  private final RpcTestContext context = new RpcTestContext().initialized();

  @Test
  void add_ProjectScope_ReturnsEntryOfThatProject() {
    // Act
    JsonNode entry = context.result("memory.add", "{\"text\":\" Тесты: ./gradlew test \","
        + "\"scope\":\"project\",\"cwd\":" + context.json(project) + "}");

    // Assert
    assertThat(entry.path("text").asString()).isEqualTo("Тесты: ./gradlew test");
    assertThat(entry.path("scope").asString()).isEqualTo("project");
    assertThat(entry.path("project").asString()).isEqualTo(project.toString());
    assertThat(entry.path("id").asString()).hasSize(36).endsWith(entry.path("shortId").asString());
    assertThat(entry.path("createdAt").asString()).isEqualTo("2026-10-29T16:30:51Z");
  }

  @Test
  void add_WithoutScope_SavesGlobalEntry() {
    // Act
    JsonNode entry = context.result("memory.add", "{\"text\":\"Отвечай по-русски\"}");

    // Assert
    assertThat(entry.path("scope").asString()).isEqualTo("global");
    assertThat(entry.path("project").isNull()).isTrue();
    assertThat(context.memory.findAll()).extracting(MemoryEntry::scope)
        .containsExactly(MemoryScope.GLOBAL);
  }

  @Test
  void add_UnknownScopeOrNoText_IsInvalidParams() {
    // Act
    JsonNode scope = context.error("memory.add", "{\"text\":\"x\",\"scope\":\"team\"}");
    JsonNode text = context.error("memory.add", "{\"scope\":\"global\"}");

    // Assert
    assertThat(scope.path("code").asInt()).isEqualTo(-32602);
    assertThat(text.path("code").asInt()).isEqualTo(-32602);
    assertThat(context.memory.findAll()).isEmpty();
  }

  @Test
  void list_ByCwd_ReturnsGlobalAndOwnProjectWithoutCwdEverything() {
    // Arrange
    add("{\"text\":\"global\"}");
    add("{\"text\":\"own\",\"scope\":\"project\",\"cwd\":" + context.json(project) + "}");
    add("{\"text\":\"other\",\"scope\":\"project\",\"cwd\":" + context.json(other) + "}");

    // Act
    JsonNode own = context.result("memory.list", "{\"cwd\":" + context.json(project) + "}");
    JsonNode all = context.result("memory.list", null);

    // Assert
    assertThat(own.path("entries").findValuesAsString("text")).containsExactly("global", "own");
    assertThat(all.path("entries").findValuesAsString("text")).hasSize(3).startsWith("global");
  }

  @Test
  void list_EntriesOfAgents_AreLeftOutWhileTheProtocolCannotNameThem() {
    // Arrange
    Instant now = Instant.parse("2026-12-24T10:00:00Z");
    add("{\"text\":\"shared\"}");
    context.memory.save(new MemoryEntry(
        MemoryId.newId(), MemoryScope.GLOBAL, null, "own", now, now, "lead"));

    // Act
    JsonNode result = context.result("memory.list", null);

    // Assert
    assertThat(result.path("entries").findValuesAsString("text")).containsExactly("shared");
  }

  @Test
  void updateAndDelete_ByShortId_ChangeAndRemoveEntry() {
    // Arrange
    String shortId = add("{\"text\":\"старое\"}").path("shortId").asString();

    // Act
    JsonNode updated = context.result("memory.update",
        "{\"id\":\"" + shortId + "\",\"text\":\"новое\"}");
    JsonNode deleted = context.result("memory.delete", "{\"id\":\"" + shortId + "\"}");

    // Assert
    assertThat(updated.path("text").asString()).isEqualTo("новое");
    assertThat(deleted.path("id").asString()).isEqualTo(updated.path("id").asString());
    assertThat(context.memory.findAll()).isEmpty();
  }

  @Test
  void delete_UnknownId_IsMemoryEntryNotFound() {
    // Act
    JsonNode error = context.error("memory.delete", "{\"id\":\"12345678\"}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(300_007);
  }

  @Test
  void export_WithoutPath_ReturnsMarkdownOnly() {
    // Arrange
    add("{\"text\":\"Отвечай по-русски\"}");

    // Act
    JsonNode result = context.result("memory.export", null);

    // Assert
    assertThat(result.path("markdown").asString()).startsWith("# Память")
        .contains("| Состав | вся память |", "- Отвечай по-русски");
    assertThat(result.path("path").isNull()).isTrue();
    assertThat(context.answerFiles.files()).isEmpty();
  }

  @Test
  void export_WithCwdAndPath_WritesFileInThatDirectory() {
    // Act
    JsonNode result = context.result("memory.export",
        "{\"cwd\":" + context.json(project) + ",\"path\":\"memory.md\"}");

    // Assert
    assertThat(result.path("path").asString()).isEqualTo(project.resolve("memory.md").toString());
    assertThat(context.answerFiles.files()).containsKey(project.resolve("memory.md"));
  }

  private JsonNode add(String params) {
    return context.result("memory.add", params);
  }

  @Test
  void skillsList_WithAndWithoutCwd_ListsProjectSkillsOnlyForTheProject() {
    // Arrange
    Path normalized = project.toAbsolutePath().normalize();
    context.skills.global("review", "Review a change", "Шаги")
        .project(normalized, "deploy", "Deploy the service", "Шаги");

    // Act
    JsonNode own = context.result("skills.list", "{\"cwd\":" + context.json(project) + "}");
    JsonNode global = context.result("skills.list", null);

    // Assert
    JsonNode deploy = own.path("skills").get(0);
    assertThat(deploy.path("name").asString()).isEqualTo("deploy");
    assertThat(deploy.path("source").asString()).isEqualTo("project");
    assertThat(deploy.path("path").asString())
        .isEqualTo(normalized.resolve(".harness/skills/deploy").toString());
    assertThat(own.path("skills").findValuesAsString("name")).containsExactly("deploy", "review");
    assertThat(global.path("skills").findValuesAsString("source")).containsExactly("global");
  }
}
