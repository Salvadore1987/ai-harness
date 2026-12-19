package dev.localllm.harness.bootstrap;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs {@code harness serve --stdio} as the desktop client does and adds a provider through the
 * protocol: presets, test, save, list, delete, with the key only in the request that saves it.
 */
class ServeProvidersIT {

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String KEY = "sk-rpc-secret-5678";

  @RegisterExtension
  static WireMockExtension api = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  @TempDir
  private Path home;

  private final List<JsonNode> notifications = new ArrayList<>();
  private final List<String> lines = new ArrayList<>();

  @Test
  void serve_AddProviderCycle_TestsSavesListsAndDeletesWithoutEchoingTheKey() throws Exception {
    // Arrange
    api.stubFor(get("/v1/models").willReturn(okJson("{\"object\":\"list\",\"data\":["
        + "{\"id\":\"deepseek-v4-pro\",\"object\":\"model\",\"context_window\":1048576}]}")));
    api.stubFor(post("/v1/chat/completions").willReturn(aResponse()
        .withHeader("Content-Type", "text/event-stream")
        .withBody(chunk("{\"content\":\"OK\"}", "stop") + "data: [DONE]\n\n")));
    Map<String, Object> draft = Map.of("provider", "work", "preset", "deepseek",
        "baseUrl", api.baseUrl() + "/v1", "apiKey", KEY);
    Process process = start();

    try (OutputStream stdin = process.getOutputStream();
        BufferedReader stdout = new BufferedReader(
            new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
      // Act
      JsonNode init = call(stdin, stdout, 1, "initialize", Map.of("protocolVersion", "2.1"));
      JsonNode presets = call(stdin, stdout, 2, "provider.presets.list",
          Map.of("kind", "openai-compatible"));
      JsonNode tested = call(stdin, stdout, 3, "provider.test", Map.of("draft", draft));
      JsonNode saved = call(stdin, stdout, 4, "provider.save",
          Map.of("mode", "create", "draft", draft));
      JsonNode listed = call(stdin, stdout, 5, "provider.definitions.list", Map.of());
      JsonNode providers = call(stdin, stdout, 6, "provider.list", Map.of());
      JsonNode duplicate = call(stdin, stdout, 7, "provider.save",
          Map.of("mode", "create", "draft", draft));
      JsonNode deleted = call(stdin, stdout, 8, "provider.delete", Map.of("provider", "work"));
      call(stdin, stdout, 9, "shutdown", Map.of());

      // Assert
      assertThat(init.path("result").path("protocolVersion").asString()).isEqualTo("2.1");
      assertThat(presets.path("result").path("presets").findValuesAsString("id"))
          .contains("openai", "deepseek", "openai-compatible").doesNotContain("anthropic");
      assertThat(tested.path("result").path("models").get(0).asString())
          .isEqualTo("deepseek-v4-pro");
      assertThat(tested.path("result").path("reply").asString()).isEqualTo("OK");
      JsonNode definition = saved.path("result");
      assertThat(definition.path("provider").asString()).isEqualTo("work");
      assertThat(definition.path("kind").asString()).isEqualTo("openai-compatible");
      assertThat(definition.path("source").asString()).isEqualTo("stored");
      assertThat(definition.path("hasKey").asBoolean()).isTrue();
      assertThat(definition.path("keyHint").asString()).isEqualTo("5678");
      assertThat(definition.has("apiKey")).isFalse();
      assertThat(listed.path("result").path("providers").findValuesAsString("provider"))
          .contains("ollama", "work");
      assertThat(providers.path("result").path("providers").toString())
          .contains("\"provider\":\"work\"", "\"kind\":\"openai-compatible\"",
              "\"displayName\":\"DeepSeek\"");
      assertThat(duplicate.path("error").path("data").path("harnessCode").asString())
          .isEqualTo("200008");
      assertThat(deleted.path("result").path("provider").asString()).isEqualTo("work");
      assertThat(notifications).extracting(note -> note.path("method").asString() + ":"
          + note.path("params").path("action").asString())
          .containsExactly("provider.changed:saved", "provider.changed:deleted");
      assertThat(String.join("\n", lines)).doesNotContain(KEY);
      assertThat(Files.readString(home.resolve("providers.json"), StandardCharsets.UTF_8))
          .doesNotContain(KEY);
      api.verify(postRequestedFor(urlEqualTo("/v1/chat/completions"))
          .withHeader("Authorization", equalTo("Bearer " + KEY)));
    }
    assertThat(process.waitFor(60, TimeUnit.SECONDS)).as("process exited").isTrue();
  }

  private Process start() throws IOException {
    String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    ProcessBuilder builder = new ProcessBuilder(java, "-cp",
        System.getProperty("java.class.path"), HarnessApplication.class.getName(),
        "serve", "--stdio");
    builder.environment().put("HARNESS_HOME", home.toString());
    builder.environment().put("HARNESS_OLLAMA_BASE_URL", "http://127.0.0.1:9");
    builder.environment().put("HARNESS_MASTER_KEY_STORE", "file");
    builder.environment().remove("ANTHROPIC_API_KEY");
    builder.redirectError(home.resolve("stderr.txt").toFile());
    return builder.start();
  }

  /** Sends one request and reads lines until its response, keeping the notifications. */
  private JsonNode call(OutputStream stdin, BufferedReader stdout, int id, String method,
      Map<String, Object> params) throws IOException {
    Map<String, Object> request = Map.of("jsonrpc", "2.0", "id", id, "method", method,
        "params", params);
    stdin.write((JSON.writeValueAsString(request) + "\n").getBytes(StandardCharsets.UTF_8));
    stdin.flush();
    while (true) {
      String line = stdout.readLine();
      assertThat(line).as("response to " + method).isNotNull();
      lines.add(line);
      JsonNode message = JSON.readTree(line);
      if (message.has("id") && message.path("id").asInt() == id) {
        return message;
      }
      if (message.path("method").asString().startsWith("provider.")) {
        notifications.add(message);
      }
    }
  }

  private static String chunk(String delta, String finishReason) {
    return "data: {\"id\":\"c1\",\"object\":\"chat.completion.chunk\",\"created\":1,"
        + "\"model\":\"deepseek-v4-pro\",\"choices\":[{\"index\":0,\"delta\":" + delta
        + ",\"finish_reason\":\"" + finishReason + "\"}]}\n\n";
  }
}
