package dev.localllm.harness.adapter.openai;

import java.net.URI;
import java.util.List;
import java.util.Map;

import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.adapter.openai.config.OpenAiProperties;
import dev.localllm.harness.adapter.openai.mapper.ChatMessageOpenAiMapper;
import dev.localllm.harness.adapter.openai.mapper.ModelInfoOpenAiMapper;
import dev.localllm.harness.adapter.openai.mapper.ToolSpecOpenAiMapper;
import dev.localllm.harness.adapter.openai.mapper.UsageOpenAiMapper;
import dev.localllm.harness.adapter.openai.toolcall.ToolArgumentsValidator;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.ProviderSource;

/**
 * Settings and clients of the OpenAI-compatible adapter tests against a mock server.
 */
final class OpenAiTestSupport {

  /** API key of the tests; it must never appear in an error message. */
  static final String API_KEY = "test-key";

  /** Provider of the tests. */
  static final ProviderId PROVIDER = ProviderId.of("grok-work");

  /** Model of the tests. */
  static final String MODEL = "grok-5";

  /** Fallback context window of the tests. */
  static final int FALLBACK_CONTEXT_LENGTH = 65_536;

  private OpenAiTestSupport() {
  }

  /**
   * Settings without an output limit and with the medium reasoning effort.
   *
   * @return settings
   */
  static OpenAiProperties properties() {
    return properties(0);
  }

  /**
   * Settings with an output limit.
   *
   * @param maxTokens output limit, {@code 0} for none
   * @return settings
   */
  static OpenAiProperties properties(int maxTokens) {
    return new OpenAiProperties(maxTokens, OpenAiProperties.ReasoningEffort.MEDIUM,
        FALLBACK_CONTEXT_LENGTH);
  }

  /**
   * Client of the mock server that does not retry, so failures surface at once.
   *
   * @param baseUrl address of the mock server
   * @return client with the test key
   */
  static OpenAIClient client(String baseUrl) {
    return OpenAIOkHttpClient.builder()
        .apiKey(API_KEY)
        .baseUrl(baseUrl)
        .maxRetries(0)
        .build();
  }

  /**
   * Chat adapter wired like in a provider made by the factory.
   *
   * @param client API client
   * @param baseUrl address of the API, for the error messages
   * @param properties settings
   * @param maxCompletionTokens whether the limit is named {@code max_completion_tokens}
   * @param models models of the provider configuration
   * @return chat adapter
   */
  static OpenAiChatAdapter chatAdapter(OpenAIClient client, String baseUrl,
      OpenAiProperties properties, boolean maxCompletionTokens, List<ProviderModel> models) {
    return new OpenAiChatAdapter(PROVIDER, client, properties, maxCompletionTokens, models,
        Mappers.getMapper(ChatMessageOpenAiMapper.class),
        Mappers.getMapper(ToolSpecOpenAiMapper.class),
        Mappers.getMapper(UsageOpenAiMapper.class),
        new ToolArgumentsValidator(),
        translator(baseUrl));
  }

  /**
   * Error translator of the test provider.
   *
   * @param baseUrl address of the API
   * @return translator
   */
  static OpenAiErrorTranslator translator(String baseUrl) {
    return new OpenAiErrorTranslator(PROVIDER, baseUrl);
  }

  /**
   * Factory wired like in the application context.
   *
   * @return factory
   */
  static OpenAiCompatibleFactory factory() {
    return new OpenAiCompatibleFactory(properties(),
        Mappers.getMapper(ChatMessageOpenAiMapper.class),
        Mappers.getMapper(ToolSpecOpenAiMapper.class),
        Mappers.getMapper(UsageOpenAiMapper.class),
        Mappers.getMapper(ModelInfoOpenAiMapper.class),
        new ToolArgumentsValidator());
  }

  /**
   * Stored provider of the custom preset at an address.
   *
   * @param baseUrl address of the API
   * @param models models of the configuration
   * @param headers additional headers
   * @return definition
   */
  static ProviderDefinition definition(String baseUrl, List<ProviderModel> models,
      Map<String, String> headers) {
    return new ProviderDefinition(PROVIDER, "Grok (work)", ProviderKind.OPENAI_COMPATIBLE,
        OpenAiCompatibleFactory.CUSTOM_PRESET, URI.create(baseUrl), MODEL, models, headers, null,
        ProviderSource.STORED, null);
  }
}
