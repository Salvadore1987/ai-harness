package dev.localllm.harness.adapter.anthropic;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;

import dev.localllm.harness.adapter.anthropic.config.AnthropicProperties;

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
}
