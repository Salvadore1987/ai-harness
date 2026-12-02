package dev.localllm.harness.adapter.anthropic;

import com.anthropic.client.AnthropicClient;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.adapter.anthropic.config.AnthropicProperties;
import dev.localllm.harness.adapter.anthropic.mapper.ChatMessageAnthropicMapper;
import dev.localllm.harness.adapter.anthropic.mapper.ModelInfoAnthropicMapper;
import dev.localllm.harness.adapter.anthropic.mapper.ToolSpecAnthropicMapper;
import dev.localllm.harness.adapter.anthropic.mapper.UsageAnthropicMapper;
import dev.localllm.harness.adapter.anthropic.thinking.HistoryAssembler;
import dev.localllm.harness.adapter.anthropic.thinking.StoredTurnCodec;
import dev.localllm.harness.adapter.anthropic.toolcall.ToolInputValidator;
import dev.localllm.harness.application.model.LlmProvider;

import static org.assertj.core.api.Assertions.assertThat;

class AnthropicProviderAdaptersTest {

  private static final String BASE_URL = "http://localhost:1";

  @Test
  void isAvailable_WithApiKey_IsTrueAndStartsWithTheConfiguredModel() {
    // Arrange
    AnthropicProviderAdapters provider = provider(AnthropicTestSupport.properties(BASE_URL));

    // Act
    boolean available = provider.isAvailable();

    // Assert
    assertThat(available).isTrue();
    assertThat(provider.provider()).isEqualTo(LlmProvider.ANTHROPIC);
    assertThat(provider.defaultModel()).isEqualTo(AnthropicTestSupport.MODEL);
  }

  @Test
  void isAvailable_WithoutApiKey_IsFalse() {
    // Arrange
    AnthropicProperties properties = new AnthropicProperties("", BASE_URL,
        AnthropicTestSupport.MODEL, 64_000, AnthropicProperties.Effort.HIGH, 65_536);
    AnthropicProviderAdapters provider = provider(properties);

    // Act
    boolean available = provider.isAvailable();

    // Assert
    assertThat(available).isFalse();
  }

  private static AnthropicProviderAdapters provider(AnthropicProperties properties) {
    AnthropicClient client = AnthropicTestSupport.client(BASE_URL);
    AnthropicErrorTranslator errorTranslator = new AnthropicErrorTranslator(properties);
    return new AnthropicProviderAdapters(
        new AnthropicChatAdapter(client, properties,
            Mappers.getMapper(ChatMessageAnthropicMapper.class),
            Mappers.getMapper(ToolSpecAnthropicMapper.class),
            Mappers.getMapper(UsageAnthropicMapper.class),
            new ToolInputValidator(), errorTranslator,
            new HistoryAssembler(Mappers.getMapper(ChatMessageAnthropicMapper.class),
                new StoredTurnCodec()),
            new StoredTurnCodec()),
        new AnthropicModelCatalogAdapter(client,
            Mappers.getMapper(ModelInfoAnthropicMapper.class), errorTranslator),
        new AnthropicContextBudgetAdapter(client, properties),
        properties);
  }
}
