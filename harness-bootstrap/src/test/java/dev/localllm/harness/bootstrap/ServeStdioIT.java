package dev.localllm.harness.bootstrap;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs {@code harness serve --stdio} as a separate JVM process on pipes, the way the desktop
 * client starts it, and checks that stdout carries nothing but JSON-RPC messages.
 */
class ServeStdioIT {

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @TempDir
  private Path home;

  @Test
  void serve_InitializeGarbageAndShutdown_WritesOnlyJsonRpcLinesAndExitsWithZero()
      throws IOException, InterruptedException {
    // Arrange
    String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    ProcessBuilder builder = new ProcessBuilder(java, "-cp",
        System.getProperty("java.class.path"), HarnessApplication.class.getName(),
        "serve", "--stdio");
    builder.environment().put("HARNESS_HOME", home.toString());
    builder.environment().put("HARNESS_OLLAMA_BASE_URL", "http://127.0.0.1:9");
    builder.environment().remove("ANTHROPIC_API_KEY");
    Path stdout = home.resolve("stdout.txt");
    builder.redirectOutput(stdout.toFile());
    builder.redirectError(home.resolve("stderr.txt").toFile());

    // Act
    Process process = builder.start();
    try (OutputStream stdin = process.getOutputStream()) {
      stdin.write("""
          {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"4"}}
          {"jsonrpc":"2.0","id":2,"method":
          {"jsonrpc":"2.0","id":3,"method":"shutdown"}
          """.getBytes(StandardCharsets.UTF_8));
    }
    boolean exited = process.waitFor(60, TimeUnit.SECONDS);

    // Assert
    assertThat(exited).as("process exited").isTrue();
    assertThat(process.exitValue()).isZero();
    List<String> lines = Files.readAllLines(stdout, StandardCharsets.UTF_8);
    assertThat(lines).hasSize(3);
    List<JsonNode> messages = lines.stream().map(JSON::readTree).toList();
    assertThat(messages).allSatisfy(message ->
        assertThat(message.path("jsonrpc").asString()).isEqualTo("2.0"));
    assertThat(messages).anySatisfy(message -> {
      assertThat(message.path("id").asInt()).isEqualTo(1);
      assertThat(message.path("result").path("protocolVersion").asString()).isEqualTo("4.1");
    });
    assertThat(messages).anySatisfy(message ->
        assertThat(message.path("error").path("code").asInt()).isEqualTo(-32_700));
    assertThat(messages).anySatisfy(message -> {
      assertThat(message.path("id").asInt()).isEqualTo(3);
      assertThat(message.path("result").isObject()).isTrue();
    });
  }
}
