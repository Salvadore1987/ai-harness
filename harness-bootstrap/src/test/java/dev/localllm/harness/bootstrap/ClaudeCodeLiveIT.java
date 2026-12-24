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
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The acceptance scenario of Claude Code as the agent engine (ADR-013) on the installed and
 * signed-in {@code claude}: {@code harness serve --stdio} in a separate JVM, driven as the
 * desktop client drives it. An agent turn with {@code read_file} and {@code run_command}, a
 * fact saved to the memory, a turn cancelled in the middle of a tool call, then a restart of
 * the harness and a turn of the resumed session that remembers the first one. Also a chat without
 * a project that calls an agent, and the cancellation of such a turn.
 *
 * <p>Started with {@code ./gradlew :harness-bootstrap:test -PincludeTags=live-claude-code};
 * skipped without {@code claude} in {@code PATH}. The model is
 * {@code HARNESS_CLAUDE_CODE_MODEL} ({@code haiku} by default); the sign-in is the subscription
 * of {@code claude /login}, or the key of {@code ANTHROPIC_API_KEY} with
 * {@code HARNESS_CLAUDE_CODE_AUTH=api-key}. {@code HARNESS_CLAUDE_CODE_LIVE_BINARY} runs a
 * harness binary, such as the native one, instead of the JVM of the tests.
 */
@Tag("live-claude-code")
@EnabledIf("claudeInstalled")
class ClaudeCodeLiveIT {

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PROVIDER = "claude-code";
  private static final long TIMEOUT_SECONDS = 180;
  private static final String MARKER = "harness-marker-4711";

  @TempDir
  private Path home;

  @TempDir
  private Path project;

  private Process process;
  private OutputStream stdin;
  private BlockingQueue<String> stdout;
  private final List<JsonNode> received = new ArrayList<>();
  private final Set<Integer> consumed = new HashSet<>();
  private int nextId;

  static boolean claudeInstalled() {
    try {
      Process version = new ProcessBuilder("claude", "--version").redirectErrorStream(true)
          .start();
      return version.waitFor(20, TimeUnit.SECONDS) && version.exitValue() == 0;
    } catch (IOException e) {
      return false;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
  }

  @AfterEach
  void stopHarness() {
    if (process != null) {
      process.destroyForcibly();
    }
  }

  @Test
  void agentEngine_ToolsMemoryCancelAndResume_WorkThroughTheHarness() throws Exception {
    // Arrange
    Files.writeString(project.resolve("Calc.java"),
        "class Calc {\n  int multiplyByThree(int value) {\n    return value * 3;\n  }\n}\n",
        StandardCharsets.UTF_8);
    startHarness();
    request("provider.save", "{\"mode\":\"create\",\"draft\":" + draft() + "}");
    String cwd = JSON.writeValueAsString(project.toString());
    request("session.start", "{\"cwd\":" + cwd + ",\"provider\":\"" + PROVIDER
        + "\",\"mode\":\"agent\"}");

    // Act: tools
    String toolsTurn = send("Read Calc.java with read_file, then run the shell command "
        + "`echo " + MARKER + "` with run_command. Answer in one line: the name of the method "
        + "in Calc.java and the output of the command.");
    JsonNode toolsComplete = awaitTurnEnd(toolsTurn);
    List<JsonNode> toolResults = toolResults(toolsTurn);
    String toolsAnswer = answer(toolsTurn);

    // Act: memory
    String memoryTurn = send("Save to the long-term memory with memory_save: "
        + "\"The build of this project runs with make e2e\". Then answer: saved.");
    JsonNode memoryComplete = awaitTurnEnd(memoryTurn);

    // Act: cancel in the middle of a tool call
    String slowTurn = send("Run the shell command `sleep 60` with run_command and report when "
        + "it is done.");
    awaitMessage(message -> "turn.toolCall".equals(message.path("method").asString(null))
        && slowTurn.equals(message.path("params").path("turnId").asString(null)));
    request("turn.cancel", "{\"turnId\":\"" + slowTurn + "\"}");
    JsonNode slowComplete = awaitTurnEnd(slowTurn);

    // Act: restart and resume
    request("shutdown", null);
    stdin.close();
    boolean exited = process.waitFor(60, TimeUnit.SECONDS);
    startHarness();
    request("session.resume", "{\"cwd\":" + cwd + "}");
    String resumedTurn = send("Without calling any tool: what was the shell marker you "
        + "echoed earlier in this conversation? Answer with the marker only.");
    JsonNode resumedComplete = awaitTurnEnd(resumedTurn);

    // Assert
    assertThat(toolsComplete.path("status").asString()).isEqualTo("completed");
    assertThat(toolResults).extracting(result -> result.path("name").asString())
        .contains("read_file", "run_command");
    assertThat(toolResults).allSatisfy(result ->
        assertThat(result.path("ok").asBoolean()).as(result.toString()).isTrue());
    assertThat(toolsAnswer).contains("multiplyByThree").contains(MARKER);
    assertThat(memoryComplete.path("status").asString()).isEqualTo("completed");
    assertThat(Files.readString(home.resolve("memory.jsonl"), StandardCharsets.UTF_8))
        .contains("make e2e");
    assertThat(slowComplete.path("status").asString()).isEqualTo("cancelled");
    assertThat(exited).as("the first harness exited").isTrue();
    assertThat(resumedComplete.path("status").asString()).isEqualTo("completed");
    assertThat(answer(resumedTurn)).contains(MARKER);
  }

  @Test
  void chat_NamedAgentOnClaudeCode_AnswersAndStopsWithTheTurn() throws Exception {
    // Arrange
    Path agents = Files.createDirectories(home.resolve("agents"));
    Files.writeString(agents.resolve("java-reviewer.md"), "---\nname: java-reviewer\n"
        + "description: Reviews Java code\nprovider: " + PROVIDER + "\nmodel: " + model()
        + "\n---\nYou review Java code. Answer with a short list of mistakes.\n",
        StandardCharsets.UTF_8);
    startHarness();
    request("provider.save", "{\"mode\":\"create\",\"draft\":" + draft() + "}");
    Path chats = Files.createDirectories(home.resolve("chats"));
    request("session.start", "{\"cwd\":" + JSON.writeValueAsString(chats.toString())
        + ",\"provider\":\"" + PROVIDER + "\",\"mode\":\"chat\"}");

    // Act: the agent answers
    String agentTurn = send("Let java-reviewer check this method and report its answer: "
        + "int add(int a, int b) { return a * b; }");
    JsonNode agentComplete = awaitTurnEnd(agentTurn);
    List<JsonNode> results = toolResults(agentTurn);

    // Act: cancel while the agent works
    String slowTurn = send("Let java-reviewer write a review of 3000 words about the class "
        + "java.util.HashMap, from memory.");
    awaitMessage(message -> "turn.toolCall".equals(message.path("method").asString(null))
        && slowTurn.equals(message.path("params").path("turnId").asString(null)));
    boolean agentRan = awaitClaudeProcesses(2);
    // Its feed is not sent to the client, so only time tells that it has begun to answer.
    Thread.sleep(4000);
    request("turn.cancel", "{\"turnId\":\"" + slowTurn + "\"}");
    JsonNode slowComplete = awaitTurnEnd(slowTurn);
    boolean agentStopped = awaitClaudeProcesses(1);

    // Act: the chat goes on in its process
    String nextTurn = send("Answer without any tool: OK");
    JsonNode nextComplete = awaitTurnEnd(nextTurn);

    // Assert
    assertThat(agentComplete.path("status").asString()).isEqualTo("completed");
    assertThat(results).singleElement().satisfies(result -> {
      assertThat(result.path("name").asString()).isEqualTo("agent_run");
      assertThat(result.path("ok").asBoolean()).as(result.toString()).isTrue();
      assertThat(result.toString()).contains("[java-reviewer: ");
    });
    assertThat(answer(agentTurn)).isNotBlank();
    assertThat(agentRan).as("the agent had a process of its own").isTrue();
    assertThat(slowComplete.path("status").asString()).isEqualTo("cancelled");
    assertThat(agentStopped).as("the process of the agent ended").isTrue();
    assertThat(nextComplete.path("status").asString()).isEqualTo("completed");
  }

  /** Waits until the harness has this many {@code claude} processes. */
  private boolean awaitClaudeProcesses(int expected) throws InterruptedException {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
    while (System.nanoTime() < deadline) {
      // Only the processes the harness started itself: claude may have children of its own.
      if (process.children().count() == expected) {
        return true;
      }
      Thread.sleep(100);
    }
    return false;
  }

  private void startHarness() throws Exception {
    String binary = System.getenv("HARNESS_CLAUDE_CODE_LIVE_BINARY");
    String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    ProcessBuilder builder = binary != null && !binary.isBlank()
        ? new ProcessBuilder(binary, "serve", "--stdio")
        : new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
            HarnessApplication.class.getName(), "serve", "--stdio");
    builder.environment().put("HARNESS_HOME", home.toString());
    builder.environment().put("HARNESS_MASTER_KEY_STORE", "file");
    builder.redirectError(ProcessBuilder.Redirect.appendTo(home.resolve("stderr.txt").toFile()));
    process = builder.start();
    stdin = process.getOutputStream();
    BlockingQueue<String> lines = new LinkedBlockingQueue<>();
    stdout = lines;
    Process started = process;
    Thread.ofVirtual().start(() -> {
      try (BufferedReader reader = new BufferedReader(
          new InputStreamReader(started.getInputStream(), StandardCharsets.UTF_8))) {
        reader.lines().forEach(lines::add);
      } catch (IOException e) {
        lines.add("{\"stdoutClosed\":" + JSON.writeValueAsString(e.getMessage()) + "}");
      }
    });
    received.clear();
    consumed.clear();
    nextId = 1;
    request("initialize", "{\"protocolVersion\":\"4\",\"client\":\"live-it\"}");
  }

  private static String model() {
    return Objects.requireNonNullElse(System.getenv("HARNESS_CLAUDE_CODE_MODEL"), "haiku");
  }

  private static String draft() {
    boolean apiKey = "api-key".equals(System.getenv("HARNESS_CLAUDE_CODE_AUTH"));
    String key = System.getenv("ANTHROPIC_API_KEY");
    return "{\"provider\":\"" + PROVIDER + "\",\"preset\":\"claude-code\",\"defaultModel\":"
        + JSON.writeValueAsString(model()) + ",\"options\":{\"auth\":\""
        + (apiKey ? "api-key" : "subscription") + "\"}"
        + (apiKey && key != null ? ",\"apiKey\":" + JSON.writeValueAsString(key) : "") + "}";
  }

  private String send(String text) throws Exception {
    return request("turn.send", "{\"text\":" + JSON.writeValueAsString(text) + "}")
        .path("turnId").asString();
  }

  private JsonNode awaitTurnEnd(String turnId) throws Exception {
    JsonNode end = awaitMessage(message -> {
      String method = message.path("method").asString("");
      return ("turn.complete".equals(method) || "turn.error".equals(method))
          && turnId.equals(message.path("params").path("turnId").asString(null));
    });
    assertThat(end.path("method").asString()).as("turn failed: " + end)
        .isEqualTo("turn.complete");
    return end.path("params");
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

  private JsonNode awaitMessage(Predicate<JsonNode> wanted) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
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

  private List<JsonNode> toolResults(String turnId) {
    return notifications(turnId, "turn.toolResult");
  }

  private String answer(String turnId) {
    StringBuilder text = new StringBuilder();
    notifications(turnId, "turn.content").forEach(params ->
        text.append(params.path("text").asString()));
    return text.toString();
  }

  private List<JsonNode> notifications(String turnId, String method) {
    return received.stream()
        .filter(message -> method.equals(message.path("method").asString(null)))
        .map(message -> message.path("params"))
        .filter(params -> turnId.equals(params.path("turnId").asString(null)))
        .toList();
  }
}
