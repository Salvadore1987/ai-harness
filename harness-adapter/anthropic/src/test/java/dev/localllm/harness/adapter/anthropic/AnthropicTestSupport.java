package dev.localllm.harness.adapter.anthropic;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;

import org.mapstruct.factory.Mappers;

import dev.localllm.harness.adapter.anthropic.config.AnthropicProperties;
import dev.localllm.harness.adapter.anthropic.mapper.ChatMessageAnthropicMapper;
import dev.localllm.harness.adapter.anthropic.mapper.ModelInfoAnthropicMapper;
import dev.localllm.harness.adapter.anthropic.mapper.ToolSpecAnthropicMapper;
import dev.localllm.harness.adapter.anthropic.mapper.UsageAnthropicMapper;
import dev.localllm.harness.adapter.anthropic.thinking.HistoryAssembler;
import dev.localllm.harness.adapter.anthropic.thinking.StoredTurnCodec;
import dev.localllm.harness.adapter.anthropic.toolcall.ToolInputValidator;

/**
 * Settings and clients of the Anthropic adapter tests against a mock server.
 */
final class AnthropicTestSupport {

  /** API key of the tests; it must never appear in an error message. */
  static final String API_KEY = "test-key";

  /** Model of the tests. */
  static final String MODEL = "claude-opus-5-5";

  /** Fallback context window of the tests. */
  static final int FALLBACK_CONTEXT_LENGTH = 65_536;

  private AnthropicTestSupport() {
  }

  /**
   * Settings pointing at the mock server.
   *
   * @param baseUrl address of the mock server
   * @return settings with the test key
   */
  static AnthropicProperties properties(String baseUrl) {
    return new AnthropicProperties(API_KEY, baseUrl, MODEL, 64_000,
        AnthropicProperties.Effort.HIGH, FALLBACK_CONTEXT_LENGTH);
  }

  /**
   * Client of the mock server that does not retry, so failures surface at once.
   *
   * @param baseUrl address of the mock server
   * @return client with the test key
   */
  static AnthropicClient client(String baseUrl) {
    return AnthropicOkHttpClient.builder()
        .apiKey(API_KEY)
        .baseUrl(baseUrl)
        .maxRetries(0)
        .build();
  }

  /**
   * Chat adapter wired like in the application context.
   *
   * @param client Claude API client
   * @param properties Anthropic settings
   * @return chat adapter
   */
  static AnthropicChatAdapter chatAdapter(AnthropicClient client, AnthropicProperties properties) {
    ChatMessageAnthropicMapper messageMapper = Mappers.getMapper(ChatMessageAnthropicMapper.class);
    return new AnthropicChatAdapter(
        client,
        properties,
        messageMapper,
        Mappers.getMapper(ToolSpecAnthropicMapper.class),
        Mappers.getMapper(UsageAnthropicMapper.class),
        new ToolInputValidator(),
        new AnthropicErrorTranslator(properties),
        new HistoryAssembler(messageMapper, new StoredTurnCodec()),
        new StoredTurnCodec());
  }

  /**
   * Model catalog adapter wired like in the application context.
   *
   * @param client Claude API client
   * @param properties Anthropic settings
   * @return catalog adapter
   */
  static AnthropicModelCatalogAdapter catalogAdapter(
      AnthropicClient client, AnthropicProperties properties) {
    return new AnthropicModelCatalogAdapter(client,
        Mappers.getMapper(ModelInfoAnthropicMapper.class),
        new AnthropicErrorTranslator(properties));
  }
}
