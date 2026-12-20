package dev.localllm.harness.bootstrap;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Drives {@code harness serve --stdio} in a separate JVM on pipes, the way the desktop client
 * does, against a stubbed Ollama: a chat turn and an agent turn with a tool call, then
 * {@code shutdown}. Checks the order of the notifications and that stdout carries nothing but
 * JSON-RPC.
 */
class ServeTurnIT {

  @RegisterExtension
  static WireMockExtension ollama = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String MODEL = "qwen3.5:27b";
  private static final String CHUNK =
      "{\"model\":\"" + MODEL + "\",\"message\":{\"role\":\"assistant\",%s},%s}\n";
  private static final String DONE =
      "\"done\":true,\"done_reason\":\"stop\",\"prompt_eval_count\":20,\"eval_count\":3";

  @TempDir
  private Path home;

  @TempDir
  private Path project;

  private Process process;
  private OutputStream stdin;
  private final BlockingQueue<String> stdout = new LinkedBlockingQueue<>();
  private final List<JsonNode> received = new ArrayList<>();
  private final Set<Integer> consumed = new HashSet<>();
  private int nextId = 1;

  @BeforeEach
  void startHarness() throws IOException {
    ollama.stubFor(post("/api/show").willReturn(okJson(
        "{\"details\":{\"parameter_size\":\"27B\"},"
            + "\"capabilities\":[\"completion\",\"tools\",\"thinking\"]}")));
    ollama.stubFor(get("/api/ps").willReturn(okJson(
        "{\"models\":[{\"name\":\"" + MODEL + "\",\"context_length\":65536}]}")));
    ollama.stubFor(get("/api/tags").willReturn(okJson(
        "{\"models\":[{\"name\":\"" + MODEL + "\",\"model\":\"" + MODEL + "\"}]}")));
    Files.writeString(project.resolve("Calc.java"), "class Calc {}\n", StandardCharsets.UTF_8);
    String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    ProcessBuilder builder = new ProcessBuilder(java, "-cp",
        System.getProperty("java.class.path"), HarnessApplication.class.getName(),
        "serve", "--stdio");
    builder.environment().put("HARNESS_HOME", home.toString());
    builder.environment().put("HARNESS_OLLAMA_BASE_URL", ollama.baseUrl());
    builder.environment().remove("ANTHROPIC_API_KEY");
    builder.redirectError(home.resolve("stderr.txt").toFile());
    process = builder.start();
    stdin = process.getOutputStream();
    Thread.ofVirtual().start(() -> {
      try (BufferedReader reader = new BufferedReader(
          new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
        reader.lines().forEach(stdout::add);
      } catch (IOException e) {
        stdout.add("<stdout closed: " + e.getMessage() + ">");
      }
    });
  }

  @AfterEach
  void stopHarness() {
    process.destroyForcibly();
  }

  @Test
  void serve_ChatThenAgentTurn_StreamsNotificationsAndShutsDownCleanly() throws Exception {
    // Arrange
    ollama.stubFor(post("/api/chat").atPriority(10).willReturn(stream(
        String.format(CHUNK, "\"content\":\"\",\"thinking\":\"думаю\"", "\"done\":false")
            + String.format(CHUNK, "\"content\":\"готово\"", "\"done\":false")
            + String.format(CHUNK, "\"content\":\"\"", DONE))));
    request("initialize", "{\"protocolVersion\":\"4\",\"client\":\"it\"}");
    request("session.start", "{\"cwd\":" + JSON.writeValueAsString(project.toString()) + "}");

    // Act: a chat turn
    String chatTurn = request("turn.send", "{\"text\":\"привет\"}").path("turnId").asString();
    JsonNode chatComplete = awaitNotification("turn.complete");

    // Act: an agent turn that reads a file
    ollama.stubFor(post("/api/chat").inScenario("agent")
        .whenScenarioStateIs(Scenario.STARTED).willSetStateTo("called")
        .willReturn(stream(String.format(CHUNK, "\"content\":\"\",\"tool_calls\":["
            + "{\"function\":{\"name\":\"read_file\",\"arguments\":{\"path\":\"Calc.java\"}}}]",
            "\"done\":false") + String.format(CHUNK, "\"content\":\"\"", DONE))));
    request("mode.set", "{\"mode\":\"agent\"}");
    String agentTurn = request("turn.send", "{\"text\":\"прочитай @Calc.java\"}")
        .path("turnId").asString();
    JsonNode agentComplete = awaitNotification("turn.complete");
    JsonNode shutdown = request("shutdown", null);
    stdin.close();
    boolean exited = process.waitFor(60, TimeUnit.SECONDS);

    // Assert
    assertThat(exited).as("process exited").isTrue();
    assertThat(process.exitValue()).isZero();
    assertThat(shutdown.isObject()).isTrue();
    assertThat(chatComplete.path("turnId").asString()).isEqualTo(chatTurn);
    assertThat(chatComplete.path("status").asString()).isEqualTo("completed");
    assertThat(chatComplete.path("promptTokens").asInt()).isEqualTo(20);
    assertThat(methodsOf(chatTurn))
        .containsSubsequence("turn.thinking", "turn.content", "turn.complete")
        .doesNotContain("turn.error");
    assertThat(agentComplete.path("turnId").asString()).isEqualTo(agentTurn);
    assertThat(methodsOf(agentTurn))
        .containsSubsequence("turn.toolCall", "turn.toolResult", "turn.content", "turn.complete");
    JsonNode toolResult = paramsOf(agentTurn, "turn.toolResult");
    assertThat(toolResult.path("name").asString()).isEqualTo("read_file");
    assertThat(toolResult.path("ok").asBoolean()).isTrue();
    assertThat(toolResult.path("output").asString()).contains("class Calc {}");
    assertThat(received).allSatisfy(message ->
        assertThat(message.path("jsonrpc").asString()).isEqualTo("2.0"));
  }

  @Test
  void serve_WriteInManualMode_AsksTheClientAndWritesAfterConsent() throws Exception {
    // Arrange
    ollama.stubFor(post("/api/chat").atPriority(10).willReturn(stream(
        String.format(CHUNK, "\"content\":\"готово\"", "\"done\":false")
            + String.format(CHUNK, "\"content\":\"\"", DONE))));
    ollama.stubFor(post("/api/chat").inScenario("write")
        .whenScenarioStateIs(Scenario.STARTED).willSetStateTo("called")
        .willReturn(stream(String.format(CHUNK, "\"content\":\"\",\"tool_calls\":["
            + "{\"function\":{\"name\":\"write_file\",\"arguments\":"
            + "{\"path\":\"note.txt\",\"content\":\"привет\"}}}]",
            "\"done\":false") + String.format(CHUNK, "\"content\":\"\"", DONE))));
    request("initialize", "{\"protocolVersion\":\"4\",\"client\":\"it\"}");
    JsonNode state = request(
        "session.start", "{\"cwd\":" + JSON.writeValueAsString(project.toString()) + "}");
    request("turn.send", "{\"text\":\"создай заметку\"}");

    // Act
    JsonNode question = awaitNotification("approval.requested");
    boolean writtenBeforeConsent = Files.exists(project.resolve("note.txt"));
    JsonNode answer = request("approval.respond", "{\"approvalId\":"
        + JSON.writeValueAsString(question.path("approvalId").asString())
        + ",\"answer\":\"allow\"}");
    awaitNotification("turn.complete");

    // Assert
    assertThat(state.path("mode").asString()).isEqualTo("manual");
    assertThat(question.path("name").asString()).isEqualTo("write_file");
    assertThat(question.path("diff").asString()).contains("+привет");
    assertThat(writtenBeforeConsent).isFalse();
    assertThat(answer.path("accepted").asBoolean()).isTrue();
    assertThat(project.resolve("note.txt")).hasContent("привет");
  }

  @Test
  void serve_KnowledgeBase_CreatesIndexesSearchesExportsAndImports() throws Exception {
    // Arrange
    ollama.stubFor(post("/api/embed").willReturn(okJson(
        "{\"model\":\"qwen3-embedding:0.6b\",\"embeddings\":[[1,0,0,0]]}")));
    Files.writeString(project.resolve("ports.md"), "Порт 7431\n", StandardCharsets.UTF_8);
    String file = JSON.writeValueAsString(project.resolve("ports.md").toString());
    String bundle = JSON.writeValueAsString(home.resolve("docs.zip").toString());
    request("initialize", "{\"protocolVersion\":\"4\",\"client\":\"it\"}");

    // Act
    JsonNode created = request("knowledge.create",
        "{\"name\":\"docs\",\"sources\":[" + file + "]}");
    String id = "{\"collection\":" + JSON.writeValueAsString(created.path("id").asString());
    JsonNode indexed = request("knowledge.index", id + "}");
    JsonNode progress = awaitNotification("knowledge.progress");
    JsonNode found = request("knowledge.search", "{\"query\":\"порт\"}");
    JsonNode exported = request("knowledge.export", id + ",\"path\":" + bundle + "}");
    JsonNode imported = request("knowledge.import", "{\"path\":" + bundle + "}");
    JsonNode listed = request("knowledge.list", null);

    // Assert
    assertThat(indexed.path("indexed").asInt()).isEqualTo(1);
    assertThat(progress.path("collection").asString()).isEqualTo("docs");
    assertThat(found.path("hits").path(0).path("text").asString()).contains("Порт 7431");
    assertThat(Path.of(exported.path("file").asString())).isNotEmptyFile();
    assertThat(imported.path("collection").asString()).isEqualTo("docs-2");
    assertThat(imported.path("reembedded").asBoolean()).isFalse();
    assertThat(listed.path("collections").findValuesAsString("name"))
        .containsExactly("docs", "docs-2");
  }

  private JsonNode request(String method, String params) throws Exception {
    int id = nextId++;
    String line = "{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"method\":\"" + method + "\""
        + (params == null ? "" : ",\"params\":" + params) + "}\n";
    stdin.write(line.getBytes(StandardCharsets.UTF_8));
    stdin.flush();
    JsonNode response = awaitMessage(message -> message.path("id").asInt(-1) == id);
    assertThat(response.has("error")).as(method + " failed: " + response).isFalse();
    return response.path("result");
  }

  private JsonNode awaitNotification(String method) throws Exception {
    return awaitMessage(message -> method.equals(message.path("method").asString(null)))
        .path("params");
  }

  private JsonNode awaitMessage(Predicate<JsonNode> wanted) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
    int index = 0;
    while (true) {
      for (; index < received.size(); index++) {
        if (!consumed.contains(index) && wanted.test(received.get(index))) {
          consumed.add(index);
          return received.get(index);
        }
      }
      if (System.nanoTime() > deadline) {
        throw new AssertionError("Timed out; received " + received + "; stderr: "
            + Files.readString(home.resolve("stderr.txt"), StandardCharsets.UTF_8));
      }
      String line = stdout.poll(100, TimeUnit.MILLISECONDS);
      if (line != null) {
        received.add(JSON.readTree(line));
      }
    }
  }

  private List<String> methodsOf(String turnId) {
    return received.stream()
        .filter(message -> turnId.equals(message.path("params").path("turnId").asString(null)))
        .map(message -> message.path("method").asString())
        .toList();
  }

  private JsonNode paramsOf(String turnId, String method) {
    return received.stream()
        .filter(message -> method.equals(message.path("method").asString(null)))
        .map(message -> message.path("params"))
        .filter(params -> turnId.equals(params.path("turnId").asString(null)))
        .findFirst()
        .orElseThrow();
  }

  private static ResponseDefinitionBuilder stream(String body) {
    return aResponse().withHeader("Content-Type", "application/x-ndjson").withBody(body);
  }
}
