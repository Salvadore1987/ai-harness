package dev.localllm.harness.bootstrap;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Drives a chat with agents through {@code harness serve --stdio} in a separate process against a
 * stubbed Ollama: the agents are saved over the protocol, two of them work at a time, one asks
 * for consent, and a turn is cancelled while an agent works.
 */
class ServeAgentsIT {

  @RegisterExtension
  static WireMockExtension ollama = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String MODEL = "qwen3.5:27b";
  private static final String CHUNK =
      "{\"model\":\"" + MODEL + "\",\"message\":{\"role\":\"assistant\",%s},\"done\":false}\n";
  private static final String DONE = "{\"model\":\"" + MODEL
      + "\",\"message\":{\"role\":\"assistant\",\"content\":\"\"},\"done\":true,"
      + "\"done_reason\":\"stop\",\"prompt_eval_count\":20,\"eval_count\":3}\n";
  private static final int SLOW_MS = 20_000;

  @TempDir
  private Path home;

  @TempDir
  private Path project;

  private Process process;
  private OutputStream stdin;
  private final BlockingQueue<String> stdout = new LinkedBlockingQueue<>();
  private final List<JsonNode> received = new ArrayList<>();
  private int nextId = 1;

  /**
   * Command that starts the harness.
   *
   * @return program and its arguments
   */
  List<String> harness() {
    return List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
        System.getProperty("java.class.path"), HarnessApplication.class.getName());
  }

  @BeforeEach
  void startHarness() throws Exception {
    ollama.stubFor(post("/api/show").willReturn(okJson(
        "{\"details\":{\"parameter_size\":\"27B\"},"
            + "\"capabilities\":[\"completion\",\"tools\",\"thinking\"]}")));
    ollama.stubFor(get("/api/ps").willReturn(okJson(
        "{\"models\":[{\"name\":\"" + MODEL + "\",\"context_length\":65536}]}")));
    ollama.stubFor(get("/api/tags").willReturn(okJson(
        "{\"models\":[{\"name\":\"" + MODEL + "\",\"model\":\"" + MODEL + "\"}]}")));
    // The chat calls both agents and answers once their results are in the request.
    ollama.stubFor(post("/api/chat").atPriority(10).willReturn(stream(calls(
        call("agent_run", "{\"agent\":\"reader\",\"task\":\"прочитай\"}"),
        call("agent_run", "{\"agent\":\"writer\",\"task\":\"запиши\"}")))));
    ollama.stubFor(post("/api/chat").atPriority(5)
        .withRequestBody(containing("ОТВЕТ-ЧИТАТЕЛЯ"))
        .willReturn(stream(content("итог"))));

    List<String> command = new ArrayList<>(harness());
    command.addAll(List.of("serve", "--stdio"));
    ProcessBuilder builder = new ProcessBuilder(command);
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
    request("initialize", "{\"protocolVersion\":\"4.2\",\"client\":\"it\"}");
    saveAgent("reader", "Ты читатель.");
    saveAgent("writer", "Ты писатель.");
  }

  @AfterEach
  void stopHarness() {
    process.destroyForcibly();
  }

  @Test
  void turn_TwoParallelAgentsAndAQuestion_MarksTheirWorkAndKeepsTheRecord() throws Exception {
    // Arrange: each agent is slow, so their work overlaps
    agentAnswers("Ты читатель.", stream(content("ОТВЕТ-ЧИТАТЕЛЯ")).withFixedDelay(1000));
    agentAnswers("Ты писатель.", stream(calls(
        call("write_file", "{\"path\":\"note.txt\",\"content\":\"привет\"}")))
        .withFixedDelay(1000));
    ollama.stubFor(post("/api/chat").atPriority(1)
        .withRequestBody(containing("Ты писатель.")).withRequestBody(containing("Created "))
        .willReturn(stream(content("записано"))));
    String chat = startSession(true).path("sessionId").asString();
    request("turn.send", "{\"text\":\"поручи агентам\"}");

    // Act
    JsonNode question = await("approval.requested");
    request("approval.respond", "{\"approvalId\":\""
        + question.path("approvalId").asString() + "\",\"answer\":\"allow\"}");
    JsonNode complete = await("turn.complete");
    String reader = callOf("reader");
    String writer = callOf("writer");
    JsonNode history = request("session.agentHistory", "{\"sessionId\":\"" + chat
        + "\",\"subagentId\":\"" + writer + "\"}");
    JsonNode exported = request("session.export", "{\"includeAgents\":true}");
    JsonNode document = request("agent.doc", cwd());
    JsonNode file = request("agent.export", "{\"cwd\":"
        + JSON.writeValueAsString(project.toString())
        + ",\"name\":\"reader\",\"modelInherit\":true}");
    JsonNode listed = request("agent.list", cwd());

    // Assert
    assertThat(complete.path("status").asString()).isEqualTo("completed");
    assertThat(question.path("name").asString()).isEqualTo("write_file");
    assertThat(question.path("agent").asString()).isEqualTo("writer");
    assertThat(question.path("subagentId").asString()).isEqualTo(writer);
    assertThat(project.resolve("note.txt")).hasContent("привет");
    assertThat(texts(reader)).isEqualTo("ОТВЕТ-ЧИТАТЕЛЯ");
    assertThat(texts(writer)).isEqualTo("записано");
    assertThat(texts(null)).isEqualTo("итог");
    assertThat(indexOf(message -> isCall(message, "writer")))
        .as("both agents are called before either ends")
        .isLessThan(indexOf(message -> isResult(message, reader)));
    assertThat(history.path("messages").findValuesAsString("content")).contains("записано");
    assertThat(exported.path("markdown").asString()).contains("записано");
    assertThat(document.path("markdown").asString()).contains("Ты писатель.");
    assertThat(file.path("markdown").asString()).contains("model: inherit");
    assertThat(listed.path("agents").findValuesAsString("name"))
        .containsExactly("reader", "writer");
  }

  @Test
  void turn_CancelledWhileAgentsWork_EndsAtOnce() throws Exception {
    // Arrange
    agentAnswers("Ты читатель.", stream(content("поздно")).withFixedDelay(SLOW_MS));
    agentAnswers("Ты писатель.", stream(content("поздно")).withFixedDelay(SLOW_MS));
    startSession(true);
    String turn = request("turn.send", "{\"text\":\"поручи агентам\"}")
        .path("turnId").asString();
    awaitMessage(message -> isCall(message, "writer"));
    long started = System.nanoTime();

    // Act
    JsonNode cancelled = request("turn.cancel", "{\"turnId\":\"" + turn + "\"}");
    JsonNode complete = await("turn.complete");

    // Assert
    assertThat(cancelled.path("cancelled").asBoolean()).isTrue();
    assertThat(complete.path("status").asString()).isEqualTo("cancelled");
    assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)).isLessThan(SLOW_MS);
  }

  @Test
  void turn_AgentTheModelChose_AsksBeforeItStarts() throws Exception {
    // Arrange
    startSession(false);
    request("turn.send", "{\"text\":\"поручи агентам\"}");

    // Act
    JsonNode question = await("approval.requested");

    // Assert
    assertThat(question.path("reason").asString()).isEqualTo("agent_run");
    assertThat(question.has("subagentId")).isFalse();
  }

  private JsonNode startSession(boolean autostart) throws Exception {
    JsonNode state = request("session.start", "{\"cwd\":"
        + JSON.writeValueAsString(project.toString()) + ",\"agentAutostart\":" + autostart + "}");
    assertThat(state.path("agentAutostart").asBoolean()).isEqualTo(autostart);
    return state;
  }

  private void saveAgent(String name, String role) throws Exception {
    JsonNode saved = request("agent.save", "{\"cwd\":"
        + JSON.writeValueAsString(project.toString()) + ",\"scope\":\"project\",\"definition\":{"
        + "\"name\":\"" + name + "\",\"description\":\"Когда нужен " + name + "\","
        + "\"provider\":\"ollama\",\"model\":\"" + MODEL + "\",\"systemPrompt\":\"" + role
        + "\"}}");
    assertThat(saved.path("problems")).isEmpty();
  }

  private String cwd() {
    return "{\"cwd\":" + JSON.writeValueAsString(project.toString()) + "}";
  }

  private static void agentAnswers(String role, ResponseDefinitionBuilder answer) {
    ollama.stubFor(post("/api/chat").atPriority(2)
        .withRequestBody(containing(role)).willReturn(answer));
  }

  private static String content(String text) {
    return CHUNK.formatted("\"content\":\"" + text + "\"") + DONE;
  }

  private static String call(String name, String arguments) {
    return "{\"function\":{\"name\":\"" + name + "\",\"arguments\":" + arguments + "}}";
  }

  private static String calls(String... calls) {
    return CHUNK.formatted("\"content\":\"\",\"tool_calls\":[" + String.join(",", calls) + "]")
        + DONE;
  }

  private static ResponseDefinitionBuilder stream(String body) {
    return aResponse().withHeader("Content-Type", "application/x-ndjson").withBody(body);
  }

  private String callOf(String agent) {
    return received.get(indexOf(message -> isCall(message, agent)))
        .path("params").path("callId").asString();
  }

  private static boolean isCall(JsonNode message, String agent) {
    JsonNode params = message.path("params");
    return "turn.toolCall".equals(message.path("method").asString(null))
        && "agent_run".equals(params.path("name").asString())
        && params.path("arguments").asString().contains("\"" + agent + "\"");
  }

  private static boolean isResult(JsonNode message, String callId) {
    return "turn.toolResult".equals(message.path("method").asString(null))
        && callId.equals(message.path("params").path("callId").asString());
  }

  /** The answer of an agent, or of the chat for {@code null}. */
  private String texts(String subagentId) {
    StringBuilder text = new StringBuilder();
    received.stream()
        .filter(message -> "turn.content".equals(message.path("method").asString(null)))
        .map(message -> message.path("params"))
        .filter(params -> subagentId == null ? !params.has("subagentId")
            : subagentId.equals(params.path("subagentId").asString(null)))
        .forEach(params -> text.append(params.path("text").asString()));
    return text.toString();
  }

  private int indexOf(Predicate<JsonNode> wanted) {
    for (int i = 0; i < received.size(); i++) {
      if (wanted.test(received.get(i))) {
        return i;
      }
    }
    throw new AssertionError("Not received: " + received);
  }

  private JsonNode request(String method, String params) throws Exception {
    int id = nextId++;
    stdin.write(("{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"method\":\"" + method
        + "\",\"params\":" + params + "}\n").getBytes(StandardCharsets.UTF_8));
    stdin.flush();
    JsonNode response = awaitMessage(message -> message.path("id").asInt(-1) == id);
    assertThat(response.has("error")).as(method + " failed: " + response).isFalse();
    return response.path("result");
  }

  private JsonNode await(String method) throws Exception {
    return awaitMessage(message -> method.equals(message.path("method").asString(null)))
        .path("params");
  }

  /** Waits for the first message of the test that fits. */
  private JsonNode awaitMessage(Predicate<JsonNode> wanted) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
    int index = 0;
    while (true) {
      for (; index < received.size(); index++) {
        if (wanted.test(received.get(index))) {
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
}
