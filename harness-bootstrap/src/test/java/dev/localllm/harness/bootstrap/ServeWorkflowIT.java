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

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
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
 * Drives a workflow run through {@code harness serve --stdio} in a separate JVM against a stubbed
 * Ollama: start, a decision that waits, cancel, resume, the decision, then {@code shutdown}.
 * Every {@code workflow.run.*} notification of a step comes after the answer to its request.
 */
class ServeWorkflowIT {

  @RegisterExtension
  static WireMockExtension ollama = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String MODEL = "qwen3.5:27b";

  @TempDir
  private Path home;

  @TempDir
  private Path project;

  private Process process;
  private OutputStream stdin;
  private final BlockingQueue<String> stdout = new LinkedBlockingQueue<>();
  private final List<JsonNode> received = new ArrayList<>();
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
    ollama.stubFor(post("/api/chat").willReturn(aResponse()
        .withHeader("Content-Type", "application/x-ndjson")
        .withBody("{\"model\":\"" + MODEL + "\",\"message\":{\"role\":\"assistant\","
            + "\"content\":\"план\"},\"done\":false}\n"
            + "{\"model\":\"" + MODEL + "\",\"message\":{\"role\":\"assistant\","
            + "\"content\":\"\"},\"done\":true,\"done_reason\":\"stop\","
            + "\"prompt_eval_count\":20,\"eval_count\":3}\n")));
    Path workflows = Files.createDirectories(home.resolve("workflows"));
    Files.writeString(workflows.resolve("feature.yml"), """
        name: feature
        start: plan
        nodes:
          plan:
            type: agent
            provider: ollama
            model: qwen3.5:27b
            prompt: "Составь план: {{input}}"
            outcomes:
              done: [approve]
          approve:
            type: decision
            prompt: "Утвердить? {{plan}}"
            outcomes:
              approved: [end]
              rework: [plan]
        """, StandardCharsets.UTF_8);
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
  void serve_StartCancelResumeDecide_AnswersBeforeEveryNotificationOfTheRun() throws Exception {
    // Arrange
    request("initialize", "{\"protocolVersion\":\"4.1\",\"client\":\"it\"}");
    String cwd = JSON.writeValueAsString(project.toString());

    // Act
    int start = send("workflow.run.start",
        "{\"cwd\":" + cwd + ",\"name\":\"feature\",\"input\":\"кнопка\"}");
    String runId = response(start).path("result").path("runId").asString();
    int firstWait = awaitStatus("waiting");
    int cancel = send("workflow.run.cancel", "{\"runId\":\"" + runId + "\"}");
    boolean cancelled = response(cancel).path("result").path("cancelled").asBoolean();
    int resume = send("workflow.run.resume", "{\"runId\":\"" + runId + "\"}");
    response(resume);
    int secondWait = awaitStatus("waiting");
    int decide = send("workflow.run.decide", "{\"runId\":\"" + runId
        + "\",\"nodeId\":\"approve\",\"outcome\":\"approved\",\"comment\":\"да\"}");
    response(decide);
    int completed = awaitStatus("completed");
    JsonNode run = response(send("workflow.run.get", "{\"runId\":\"" + runId + "\"}"))
        .path("result").path("run");
    response(send("shutdown", null));
    stdin.close();
    boolean exited = process.waitFor(60, TimeUnit.SECONDS);

    // Assert
    assertThat(exited).as("process exited").isTrue();
    assertThat(process.exitValue()).isZero();
    assertThat(cancelled).isTrue();
    assertThat(indexOf(message -> message.path("id").asInt(-1) == start))
        .isLessThan(firstRunNotificationAfter(-1));
    assertThat(indexOf(message -> message.path("id").asInt(-1) == resume))
        .isLessThan(firstRunNotificationAfter(firstWait));
    assertThat(indexOf(message -> message.path("id").asInt(-1) == decide))
        .isLessThan(firstRunNotificationAfter(secondWait));
    assertThat(received.get(completed).path("params").path("result").asString())
        .isEqualTo("да");
    assertThat(run.path("nodes").path("plan").path("answer").asString()).isEqualTo("план");
    assertThat(run.path("nodes").path("approve").path("visits").asInt()).isEqualTo(2);
    assertThat(received).allSatisfy(message ->
        assertThat(message.path("jsonrpc").asString()).isEqualTo("2.0"));
  }

  private int firstRunNotificationAfter(int index) {
    for (int i = index + 1; i < received.size(); i++) {
      if (received.get(i).path("method").asString("").startsWith("workflow.run.")) {
        return i;
      }
    }
    throw new AssertionError("No workflow.run.* after " + index + " in " + received);
  }

  private int indexOf(Predicate<JsonNode> wanted) {
    for (int i = 0; i < received.size(); i++) {
      if (wanted.test(received.get(i))) {
        return i;
      }
    }
    throw new AssertionError("Not received: " + received);
  }

  private int awaitStatus(String status) throws Exception {
    int seen = (int) received.stream().filter(message -> isStatus(message, status)).count();
    return awaitMessage(message -> isStatus(message, status), seen + 1);
  }

  private static boolean isStatus(JsonNode message, String status) {
    return "workflow.run.changed".equals(message.path("method").asString(null))
        && status.equals(message.path("params").path("status").asString(null));
  }

  private void request(String method, String params) throws Exception {
    JsonNode response = response(send(method, params));
    assertThat(response.has("error")).as(method + " failed: " + response).isFalse();
  }

  private int send(String method, String params) throws IOException {
    int id = nextId++;
    String line = "{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"method\":\"" + method + "\""
        + (params == null ? "" : ",\"params\":" + params) + "}\n";
    stdin.write(line.getBytes(StandardCharsets.UTF_8));
    stdin.flush();
    return id;
  }

  private JsonNode response(int id) throws Exception {
    JsonNode response =
        received.get(awaitMessage(message -> message.path("id").asInt(-1) == id, 1));
    assertThat(response.has("error")).as("request " + id + " failed: " + response).isFalse();
    return response;
  }

  /** Waits until the given number of matching messages has arrived; returns the last index. */
  private int awaitMessage(Predicate<JsonNode> wanted, int count) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
    while (true) {
      int found = 0;
      for (int i = 0; i < received.size(); i++) {
        if (wanted.test(received.get(i)) && ++found == count) {
          return i;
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
