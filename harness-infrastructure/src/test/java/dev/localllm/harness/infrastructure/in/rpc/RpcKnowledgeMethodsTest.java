package dev.localllm.harness.infrastructure.in.rpc;

import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

import static org.assertj.core.api.Assertions.assertThat;

class RpcKnowledgeMethodsTest {

  @TempDir
  Path project;

  private final RpcTestContext context = new RpcTestContext().initialized();

  @BeforeEach
  void putDocuments() {
    context.documents.put(project.resolve("docs"), "a.md", "Первый");
    context.documents.put(project.resolve("docs"), "b.md", "Второй");
    context.documents.putFile(project.resolve("notes.md").toString(), "Заметка");
  }

  @Test
  void create_ProjectCollection_ReturnsItAndSendsChanged() {
    // Act
    JsonNode created = create("docs", "project");

    // Assert
    assertThat(created.path("scope").asString()).isEqualTo("project");
    assertThat(created.path("project").asString()).isEqualTo(project.toString());
    assertThat(created.path("sources").path(0).path("kind").asString()).isEqualTo("folder");
    assertThat(created.path("embeddingModel").asString()).isEqualTo("qwen3-embedding:0.6b");
    assertThat(context.notifications("knowledge.changed")).singleElement()
        .satisfies(params -> assertThat(params.path("action").asString()).isEqualTo("saved"));
  }

  @Test
  void create_WrongParams_AreRefused() {
    // Act
    JsonNode name = context.error("knowledge.create", "{}");
    JsonNode scope = context.error("knowledge.create", "{\"name\":\"a\",\"scope\":\"team\"}");
    JsonNode slug = context.error("knowledge.create", "{\"name\":\"Не slug\"}");
    JsonNode source = context.error("knowledge.create",
        "{\"name\":\"a\",\"sources\":[\"/nowhere\"]}");

    // Assert
    assertThat(name.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
    assertThat(scope.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
    assertThat(slug.path("code").asInt()).isEqualTo(200_010);
    assertThat(source.path("code").asInt()).isEqualTo(300_014);
    assertThat(source.path("message").asString()).contains("/nowhere");
    assertThat(context.knowledge.findAll()).isEmpty();
  }

  @Test
  void index_ById_SendsProgressAndAnswersWithCounts() {
    // Arrange
    String id = create("docs", "project").path("id").asString();

    // Act: no cwd, the id is enough for a collection of another directory
    JsonNode result = context.result("knowledge.index", "{\"collection\":\"" + id + "\"}");

    // Assert
    assertThat(result.path("indexed").asInt()).isEqualTo(2);
    assertThat(result.path("cancelled").asBoolean()).isFalse();
    assertThat(context.result("knowledge.list", null).path("collections").path(0)
        .path("sizeBytes").asLong()).isPositive();
    assertThat(context.notifications("knowledge.progress"))
        .extracting(params -> params.path("done").asInt()).containsExactly(0, 1, 2);
    assertThat(context.notifications("knowledge.changed").getLast().path("action").asString())
        .isEqualTo("indexed");
  }

  @Test
  void cancel_DuringIndexing_StopsIt() {
    // Arrange
    String params = "{\"collection\":\"" + create("docs", "global").path("id").asString() + "\"}";
    context.embedding.onEmbed(() -> context.result("knowledge.cancel", params));

    // Act
    JsonNode result = context.result("knowledge.index", params);
    JsonNode idle = context.result("knowledge.cancel", params);

    // Assert
    assertThat(result.path("cancelled").asBoolean()).isTrue();
    assertThat(result.path("indexed").asInt()).isEqualTo(1);
    assertThat(idle.path("cancelled").asBoolean()).isFalse();
  }

  @Test
  void stop_DuringIndexing_InterruptsItAndRefusesNewJobs() throws Exception {
    // Arrange
    String params = "{\"collection\":\"" + create("docs", "global").path("id").asString() + "\"}";
    CountDownLatch embedding = new CountDownLatch(1);
    context.embedding.onEmbed(() -> {
      embedding.countDown();
      try {
        Thread.sleep(Duration.ofSeconds(30));
      } catch (InterruptedException e) {
        throw new IllegalStateException("interrupted", e);
      }
    });
    CompletableFuture<JsonNode> indexing =
        CompletableFuture.supplyAsync(() -> context.call("knowledge.index", params));
    assertThat(embedding.await(10, TimeUnit.SECONDS)).isTrue();

    // Act
    context.rpcKnowledge.stop();

    // Assert
    assertThat(indexing.get(10, TimeUnit.SECONDS).has("error")).isTrue();
    assertThat(context.call("knowledge.index", params).has("error")).isTrue();
  }

  @Test
  void update_SourcesAndSwitch_ChangesCollection() {
    // Arrange
    create("docs", "global");

    // Act
    JsonNode updated = context.result("knowledge.update", "{\"collection\":\"docs\","
        + "\"addSources\":[" + context.json(project.resolve("notes.md")) + "],"
        + "\"removeSources\":[" + context.json(project.resolve("docs")) + "],"
        + "\"enabled\":false}");
    JsonNode kept = context.result("knowledge.update", "{\"collection\":\"docs\"}");

    // Assert
    assertThat(updated.path("sources").findValuesAsString("location"))
        .containsExactly(project.resolve("notes.md").toString());
    assertThat(updated.path("enabled").asBoolean()).isFalse();
    assertThat(kept).isEqualTo(updated);
  }

  @Test
  void list_WithoutCwd_ReturnsEveryCollection() {
    // Arrange
    create("docs", "project");
    create("notes", "global");

    // Act
    JsonNode all = context.result("knowledge.list", null);
    JsonNode other = context.result("knowledge.list",
        "{\"cwd\":" + context.json(project.getParent()) + "}");

    // Assert
    assertThat(all.path("collections").findValuesAsString("name"))
        .containsExactly("notes", "docs");
    assertThat(other.path("collections").findValuesAsString("name")).containsExactly("notes");
  }

  @Test
  void search_ReturnsHits() {
    // Arrange
    context.vectors.found(context.knowledge.global("docs", true), "Найдено", 0.9);

    // Act
    JsonNode result = context.result("knowledge.search", "{\"query\":\"что\",\"limit\":3}");

    // Assert
    assertThat(result.path("hits").path(0).path("text").asString()).isEqualTo("Найдено");
    assertThat(result.path("hits").path(0).path("score").asDouble()).isEqualTo(0.9);
  }

  @Test
  void exportAndImport_WithoutVectors_EmbedsAgainUnderFreeName() {
    // Arrange
    create("docs", "global");
    context.result("knowledge.index", "{\"collection\":\"docs\"}");
    String file = context.json(project.resolve("docs.zip"));

    // Act
    JsonNode exported = context.result("knowledge.export",
        "{\"collection\":\"docs\",\"path\":" + file + ",\"vectors\":false}");
    JsonNode imported = context.result("knowledge.import", "{\"path\":" + file + "}");
    JsonNode format = context.error("knowledge.export",
        "{\"collection\":\"docs\",\"format\":\"parquet\"}");

    // Assert
    assertThat(exported.path("chunks").asInt()).isEqualTo(2);
    assertThat(exported.path("vectors").asBoolean()).isFalse();
    assertThat(imported.path("collection").asString()).isEqualTo("docs-2");
    assertThat(imported.path("reembedded").asBoolean()).isTrue();
    assertThat(format.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
  }

  @Test
  void delete_RemovesCollectionAndSendsChanged() {
    // Arrange
    create("docs", "global");

    // Act
    context.result("knowledge.delete", "{\"collection\":\"docs\"}");
    JsonNode missing = context.error("knowledge.delete", "{\"collection\":\"docs\"}");

    // Assert
    assertThat(context.knowledge.findAll()).isEmpty();
    assertThat(missing.path("code").asInt()).isEqualTo(300_012);
    assertThat(context.notifications("knowledge.changed").getLast().path("action").asString())
        .isEqualTo("deleted");
  }

  @Test
  void toggleAndStart_SwitchTheSessionAndTheDefault() {
    // Act
    JsonNode started = context.result("session.start",
        "{\"cwd\":" + context.json(project) + ",\"knowledge\":false}");
    JsonNode toggled = context.result("knowledge.toggle", "{\"enabled\":true}");
    boolean enabled = context.connection.withState(SessionState::isKnowledgeEnabled);
    JsonNode next = context.result("session.start", "{\"cwd\":" + context.json(project) + "}");

    // Assert
    assertThat(started.path("knowledgeEnabled").asBoolean(true)).isFalse();
    assertThat(toggled.path("enabled").asBoolean()).isTrue();
    assertThat(enabled).isTrue();
    assertThat(next.path("knowledgeEnabled").asBoolean(true)).isFalse();
  }

  @Test
  void addSession_Current_IndexesConversation() {
    // Arrange
    SessionId session = new SessionId(UUID.fromString(context.result("session.start",
        "{\"cwd\":" + context.json(project) + "}").path("sessionId").asString()));
    context.conversation.append(session, new ChatMessage(Role.USER, "Вопрос"));
    context.documents.putFile(session.toString(), "Вопрос и ответ");

    // Act
    JsonNode result = context.result("knowledge.addSession", null);
    JsonNode unknown = context.error("knowledge.addSession",
        "{\"sessionId\":\"" + SessionId.newId() + "\"}");

    // Assert
    assertThat(result.path("collection").asString()).isEqualTo("conversations");
    assertThat(result.path("indexed").asInt()).isEqualTo(1);
    assertThat(context.knowledge.findAll()).extracting(KnowledgeCollection::name)
        .containsExactly("conversations");
    assertThat(unknown.path("code").asInt()).isEqualTo(300_003);
  }

  private JsonNode create(String name, String scope) {
    return context.result("knowledge.create", "{\"name\":\"" + name + "\",\"scope\":\""
        + scope + "\",\"cwd\":" + context.json(project) + ",\"sources\":["
        + context.json(project.resolve("docs")) + "]}");
  }
}
