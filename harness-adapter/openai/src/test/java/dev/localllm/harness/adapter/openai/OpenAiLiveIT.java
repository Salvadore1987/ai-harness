package dev.localllm.harness.adapter.openai;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs against a real OpenAI-compatible API; skipped without {@code OPENAI_API_KEY}.
 *
 * <p>Started with {@code ./gradlew :harness-adapter:openai:test -PincludeTags=live-openai}. The
 * address is {@code OPENAI_BASE_URL} (by default {@code https://api.openai.com/v1}), the model
 * {@code HARNESS_OPENAI_MODEL} (by default {@code gpt-5-mini}). Any API of the protocol works,
 * for example a local Ollama: {@code OPENAI_BASE_URL=http://localhost:11434/v1}.
 */
@Tag("live-openai")
@EnabledIfEnvironmentVariable(named = "OPENAI_API_KEY", matches = ".+")
class OpenAiLiveIT {

  private static final ToolSpec READ_FILE = new ToolSpec("read_file",
      "Reads a text file of the project and returns its content",
      "{\"type\":\"object\",\"properties\":{\"path\":{\"type\":\"string\","
          + "\"description\":\"Path relative to the project root\"}},"
          + "\"required\":[\"path\"],\"additionalProperties\":false}",
      ToolSource.BUILTIN, null);

  private static final String CALC_SOURCE =
      "class Calc {\n  int multiplyByThree(int value) {\n    return value * 3;\n  }\n}\n";

  private static final ProviderId PROVIDER = ProviderId.of("openai-live");

  private static String model;
  private static LlmProviderAdapters provider;

  @BeforeAll
  static void connect() {
    String baseUrl = Objects.requireNonNullElse(
        System.getenv("OPENAI_BASE_URL"), "https://api.openai.com/v1");
    model = Objects.requireNonNullElse(System.getenv("HARNESS_OPENAI_MODEL"), "gpt-5-mini");
    ProviderDefinition definition = new ProviderDefinition(PROVIDER, "OpenAI (live)",
        ProviderKind.OPENAI_COMPATIBLE, OpenAiCompatibleFactory.CUSTOM_PRESET,
        URI.create(baseUrl), model, List.of(), Map.of(), null, Map.of(), ProviderSource.STORED,
        null);
    provider = OpenAiTestSupport.factory()
        .create(definition, Optional.of(Secret.of(System.getenv("OPENAI_API_KEY"))));
  }

  @AfterAll
  static void disconnect() {
    provider.close();
  }

  @Test
  void stream_WithRealModel_StreamsTheAnswerInChunks() {
    // Arrange
    List<ChatChunk> chunks = new ArrayList<>();
    ChatRequest request = new ChatRequest(PROVIDER, model,
        List.of(new ChatMessage(Role.SYSTEM, "Answer with numbers only."),
            new ChatMessage(Role.USER, "How much is 2 + 3?")), false);

    // Act
    ChatCompletion completion = provider.stream(request, chunks::add);

    // Assert
    assertThat(completion.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(completion.content()).contains("5");
    assertThat(chunks).isNotEmpty();
    assertThat(completion.usage().promptTokens()).isPositive();
  }

  @Test
  void stream_WithTool_CallsItAndAnswersFromTheResult() {
    // Arrange
    List<ChatMessage> history = new ArrayList<>(List.of(
        new ChatMessage(Role.SYSTEM, "Use the tools to read files before answering."),
        new ChatMessage(Role.USER,
            "Read Calc.java and tell me what multiplyByThree(4) returns. "
                + "Answer with the number.")));

    // Act
    ChatCompletion call = provider.stream(
        new ChatRequest(PROVIDER, model, history, false, List.of(READ_FILE)), chunk -> { });
    history.add(ChatMessage.assistant(call.content(), call.toolCalls()));
    call.toolCalls().forEach(toolCall -> history.add(ChatMessage.toolResult(new ToolResult(
        toolCall.id(), toolCall.name(), CALC_SOURCE, false, false, Duration.ZERO))));
    ChatCompletion answer = provider.stream(
        new ChatRequest(PROVIDER, model, history, false, List.of(READ_FILE)), chunk -> { });

    // Assert
    assertThat(call.toolCallError()).isNull();
    assertThat(call.toolCalls()).isNotEmpty()
        .allSatisfy(toolCall -> assertThat(toolCall.argumentsJson()).contains("Calc.java"));
    assertThat(answer.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(answer.content()).contains("12");
  }

  @Test
  void listModels_FromTheApi_ContainsTheModelOfTheTests() {
    // Act
    List<ModelInfo> models = provider.listModels();

    // Assert
    assertThat(models).extracting(ModelInfo::name).contains(model);
    assertThat(provider.contextLength(model)).isPositive();
  }
}
