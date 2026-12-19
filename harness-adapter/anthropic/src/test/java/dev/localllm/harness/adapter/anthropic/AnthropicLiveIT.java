package dev.localllm.harness.adapter.anthropic;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import dev.localllm.harness.adapter.anthropic.config.AnthropicProperties;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ModelCapability;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.TurnStatus;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs against the real Claude API; skipped without {@code ANTHROPIC_API_KEY}.
 *
 * <p>Started with {@code ./gradlew :harness-adapter:anthropic:test -PincludeTags=live}. The
 * model is {@code HARNESS_ANTHROPIC_MODEL} (by default {@code claude-opus-5-5}), the address
 * {@code ANTHROPIC_BASE_URL}.
 */
@Tag("live")
@EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
class AnthropicLiveIT {

  private static final ToolSpec READ_FILE = new ToolSpec("read_file",
      "Reads a text file of the project and returns its content",
      "{\"type\":\"object\",\"properties\":{\"path\":{\"type\":\"string\","
          + "\"description\":\"Path relative to the project root\"}},"
          + "\"required\":[\"path\"],\"additionalProperties\":false}",
      ToolSource.BUILTIN, null);

  private static final String CALC_SOURCE =
      "class Calc {\n  int multiplyByThree(int value) {\n    return value * 3;\n  }\n}\n";

  private static AnthropicProperties properties;
  private static AnthropicClient client;

  @BeforeAll
  static void connect() {
    String baseUrl = Objects.requireNonNullElse(
        System.getenv("ANTHROPIC_BASE_URL"), "https://api.anthropic.com");
    String model = Objects.requireNonNullElse(
        System.getenv("HARNESS_ANTHROPIC_MODEL"), AnthropicTestSupport.MODEL);
    properties = new AnthropicProperties(System.getenv("ANTHROPIC_API_KEY"), baseUrl, model,
        16_000, AnthropicProperties.Effort.HIGH, AnthropicTestSupport.FALLBACK_CONTEXT_LENGTH);
    client = AnthropicOkHttpClient.builder()
        .apiKey(properties.apiKey())
        .baseUrl(properties.baseUrl())
        .build();
  }

  @AfterAll
  static void disconnect() {
    client.close();
  }

  @Test
  void stream_WithRealModel_StreamsTheAnswerInChunks() {
    // Arrange
    AnthropicChatAdapter adapter = AnthropicTestSupport.chatAdapter(client, properties);
    List<ChatChunk> chunks = new ArrayList<>();
    ChatRequest request = new ChatRequest(ProviderId.ANTHROPIC, properties.model(),
        List.of(new ChatMessage(Role.SYSTEM, "Answer with numbers only."),
            new ChatMessage(Role.USER, "Count from 1 to 30, one number per line.")), true);

    // Act
    ChatCompletion completion = adapter.stream(request, chunks::add);

    // Assert
    assertThat(completion.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(completion.content()).contains("30");
    assertThat(chunks).filteredOn(ChatChunk.Content.class::isInstance).hasSizeGreaterThan(1);
    assertThat(completion.usage().promptTokens()).isPositive();
    assertThat(completion.usage().completionTokens()).isPositive();
  }

  @Test
  void stream_InToolLoop_IsAcceptedWithTheSignedThinkingSentBack() {
    // Arrange
    AnthropicChatAdapter adapter = AnthropicTestSupport.chatAdapter(client, properties);
    List<ChatMessage> history = new ArrayList<>(List.of(new ChatMessage(Role.USER,
        "Read Calc.java with read_file and tell me the name of its only method.")));
    ChatCompletion first = adapter.stream(toolRequest(history), chunk -> { });
    history.add(ChatMessage.assistant(
        first.historyContent(), first.toolCalls(), first.providerState()));
    first.toolCalls().forEach(call -> history.add(ChatMessage.toolResult(new ToolResult(
        call.id(), call.name(), CALC_SOURCE, false, false, Duration.ZERO))));

    // Act
    ChatCompletion second = adapter.stream(toolRequest(history), chunk -> { });

    // Assert
    assertThat(first.toolCalls()).isNotEmpty()
        .allSatisfy(call -> assertThat(call.name()).isEqualTo("read_file"));
    assertThat(second.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(second.content()).contains("multiplyByThree");
  }

  @Test
  void stream_WithToolHistoryButNoTools_IsAccepted() {
    // Arrange
    AnthropicChatAdapter adapter = AnthropicTestSupport.chatAdapter(client, properties);
    List<ChatMessage> history = new ArrayList<>(List.of(new ChatMessage(Role.USER,
        "Read Calc.java with read_file and tell me the name of its only method.")));
    ChatCompletion first = adapter.stream(toolRequest(history), chunk -> { });
    history.add(ChatMessage.assistant(
        first.historyContent(), first.toolCalls(), first.providerState()));
    first.toolCalls().forEach(call -> history.add(ChatMessage.toolResult(new ToolResult(
        call.id(), call.name(), CALC_SOURCE, false, false, Duration.ZERO))));

    // Act
    ChatCompletion chat = adapter.stream(new ChatRequest(ProviderId.ANTHROPIC,
        properties.model(), history, false), chunk -> { });

    // Assert
    assertThat(first.toolCalls()).isNotEmpty();
    assertThat(chat.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(chat.content()).isNotBlank();
  }

  @Test
  void findModel_WithDefaultModel_ReportsThinkingToolsAndContextWindow() {
    // Arrange
    AnthropicModelCatalogAdapter catalog = AnthropicTestSupport.catalogAdapter(client, properties);
    AnthropicContextBudgetAdapter budget = new AnthropicContextBudgetAdapter(
        client, List.of(), AnthropicTestSupport.FALLBACK_CONTEXT_LENGTH);

    // Act
    int contextLength = budget.contextLength(properties.model());

    // Assert
    assertThat(catalog.findModel(properties.model()))
        .hasValueSatisfying(model -> assertThat(model.capabilities())
            .contains(ModelCapability.THINKING, ModelCapability.TOOLS));
    assertThat(catalog.listModels()).isNotEmpty();
    assertThat(contextLength).isGreaterThan(AnthropicTestSupport.FALLBACK_CONTEXT_LENGTH);
  }

  private static ChatRequest toolRequest(List<ChatMessage> history) {
    return new ChatRequest(ProviderId.ANTHROPIC, properties.model(), List.copyOf(history), true,
        List.of(READ_FILE));
  }
}
