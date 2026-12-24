package dev.localllm.harness.bootstrap;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.FileSystemUtils;
import picocli.CommandLine;

import dev.localllm.harness.adapter.anthropic.config.AnthropicProperties;
import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeProperties;
import dev.localllm.harness.adapter.ollama.config.OllamaProperties.ToolCallModeType;
import dev.localllm.harness.adapter.ollama.toolcall.ToolCallModeResolver;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.port.out.ToolExecutorPort;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.in.cli.HarnessCommand;
import dev.localllm.harness.infrastructure.in.cli.handlers.PicocliExceptionHandler;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Starts the whole application with the real {@code application.yml} against a stubbed Ollama.
 */
@SpringBootTest(
    classes = HarnessApplication.class,
    properties = {"harness.cli.enabled=false", "harness.home=build/test-harness-home",
        "harness.tool-call-modes.[mistral7.2]=text-json",
        "harness.mcp.headers.remote.Authorization=Bearer it-token"})
class HarnessApplicationIT {

  @RegisterExtension
  static WireMockExtension ollama = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  @RegisterExtension
  static WireMockExtension mcpServer = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .resetOnEachTest(false)
      .build();

  private static final Path HOME = Path.of("build/test-harness-home");

  @Autowired
  private HarnessCommand command;

  @Autowired
  private PicocliExceptionHandler exceptionHandler;

  @Autowired
  private ToolCallModeResolver toolCallModes;

  @Autowired
  private ToolExecutorPort toolExecutor;

  @Autowired
  private HarnessProperties harnessProperties;

  @Autowired
  private AnthropicProperties anthropicProperties;

  @Autowired
  private ClaudeCodeProperties claudeCodeProperties;

  @BeforeAll
  static void cleanHome() throws IOException {
    FileSystemUtils.deleteRecursively(HOME);
    Files.createDirectories(HOME);
    Files.writeString(HOME.resolve("mcp.json"), """
        {"mcpServers": {"broken": {"command": "/nonexistent/mcp-server"}}}
        """, StandardCharsets.UTF_8);
  }

  @DynamicPropertySource
  static void ollamaUrl(DynamicPropertyRegistry registry) {
    registry.add("harness.ollama-base-url", ollama::baseUrl);
    registry.add("spring.ai.mcp.client.streamable-http.connections.remote.url",
        mcpServer::baseUrl);
  }

  @Test
  void toolExecutor_UnavailableMcpServers_KeepsBuiltinToolsAndSendsConfiguredHeaders() {
    // Act
    List<ToolSpec> tools = toolExecutor.available();

    // Assert
    assertThat(tools).extracting(ToolSpec::name)
        .contains("read_file", "write_file", "run_command", "http_fetch")
        .noneMatch(name -> name.startsWith("mcp__"));
    mcpServer.verify(postRequestedFor(urlEqualTo("/mcp"))
        .withHeader("Authorization", equalTo("Bearer it-token")));
  }

  @Test
  void providerSettings_FromApplicationYml_StartWithOllamaAndConfigureClaude() {
    // Act & Assert
    assertThat(harnessProperties.startProvider()).isEqualTo(ProviderId.OLLAMA);
    assertThat(anthropicProperties.baseUrl()).isEqualTo("https://api.anthropic.com");
    assertThat(anthropicProperties.model()).isEqualTo("claude-opus-5-5");
    assertThat(anthropicProperties.maxTokens()).isEqualTo(64_000);
    assertThat(anthropicProperties.effort()).isEqualTo(AnthropicProperties.Effort.HIGH);
    assertThat(anthropicProperties.fallbackContextLength()).isEqualTo(65_536);
  }

  @Test
  void claudeCodeSettings_FromApplicationYml_TakeTheDefaults() {
    // Act & Assert
    assertThat(claudeCodeProperties.startupTimeout()).isEqualTo(Duration.ofSeconds(30));
    assertThat(claudeCodeProperties.commandTimeout()).isEqualTo(Duration.ofSeconds(10));
    assertThat(claudeCodeProperties.recheckAfter()).isEqualTo(Duration.ofSeconds(30));
    assertThat(claudeCodeProperties.fallbackContextLength()).isEqualTo(200_000);
  }

  @Test
  void toolCallModes_FromApplicationYmlAndProperties_AreBoundByPrefix() {
    // Act & Assert
    assertThat(toolCallModes.type("qwen3.5:27b")).isEqualTo(ToolCallModeType.NATIVE);
    assertThat(toolCallModes.type("codellama:7b")).isEqualTo(ToolCallModeType.TEXT_JSON);
    assertThat(toolCallModes.type("mistral7.2:latest")).isEqualTo(ToolCallModeType.TEXT_JSON);
    assertThat(toolCallModes.type("mistral7:latest")).isEqualTo(ToolCallModeType.NATIVE);
  }

  @Test
  void printMode_WithStubbedOllama_AnswersSendsConfiguredOptionsAndStoresSession()
      throws IOException {
    // Arrange
    ollama.stubFor(post("/api/show").willReturn(okJson(
        "{\"details\":{\"parameter_size\":\"27B\"},"
            + "\"capabilities\":[\"completion\",\"thinking\"]}")));
    ollama.stubFor(post("/api/chat").willReturn(aResponse()
        .withHeader("Content-Type", "application/x-ndjson")
        .withBody("{\"model\":\"qwen3.5:27b\","
            + "\"message\":{\"role\":\"assistant\",\"content\":\"hi\"},"
            + "\"done\":true,\"prompt_eval_count\":5,\"eval_count\":1}\n")));

    // Act
    int exitCode = new CommandLine(command)
        .setExecutionExceptionHandler(exceptionHandler)
        .execute("-p", "say hi");

    // Assert
    assertThat(exitCode).isZero();
    ollama.verify(postRequestedFor(urlEqualTo("/api/chat"))
        .withRequestBody(matchingJsonPath("$.model", equalTo("qwen3.5:27b")))
        .withRequestBody(matchingJsonPath("$.think", equalTo("true")))
        .withRequestBody(matchingJsonPath("$.keep_alive", equalTo("30m")))
        .withRequestBody(matchingJsonPath("$.options.num_ctx", equalTo("65536"))));
    List<Path> sessions;
    try (Stream<Path> files = Files.list(HOME.resolve("sessions"))) {
      sessions = files.toList();
    }
    assertThat(sessions).singleElement().satisfies(file ->
        assertThat(Files.readAllLines(file, StandardCharsets.UTF_8))
            .hasSize(6)
            .satisfies(lines -> {
              assertThat(lines.get(0)).contains("\"type\":\"meta\"", "\"title\":\"say hi\"");
              assertThat(lines.get(1)).contains("\"type\":\"settings\"", "\"memoryEnabled\":true");
              assertThat(lines.get(2)).contains("\"memoryEnabled\":true,\"knowledgeEnabled\":true");
              assertThat(lines.get(3)).contains("\"agentAutostart\":false");
              assertThat(lines.get(5)).contains("\"role\":\"ASSISTANT\"", "\"content\":\"hi\"");
            }));
  }
}
