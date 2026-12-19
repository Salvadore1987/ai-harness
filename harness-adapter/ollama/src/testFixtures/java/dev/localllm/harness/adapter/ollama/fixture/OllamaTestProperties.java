package dev.localllm.harness.adapter.ollama.fixture;

import java.util.Map;

import dev.localllm.harness.adapter.ollama.config.OllamaProperties.ToolCallModeType;
import dev.localllm.harness.adapter.ollama.config.OllamaProperties;

/**
 * Ollama settings for tests.
 */
public final class OllamaTestProperties {

  /** Context window configured in tests. */
  public static final int NUM_CTX = 65536;

  /** Embedding model configured in tests. */
  public static final String EMBEDDING_MODEL = "qwen3-embedding:0.6b";

  private OllamaTestProperties() {
  }

  /**
   * Settings with the given Ollama address and the default tool call modes.
   *
   * @param baseUrl Ollama address
   * @return settings
   */
  public static OllamaProperties create(String baseUrl) {
    return create(baseUrl, Map.of("codellama", ToolCallModeType.TEXT_JSON),
        ToolCallModeType.NATIVE);
  }

  /**
   * Settings with the given Ollama address and tool call modes.
   *
   * @param baseUrl Ollama address
   * @param modes tool call mode by model name prefix
   * @param defaultMode tool call mode of models no prefix matches
   * @return settings
   */
  public static OllamaProperties create(String baseUrl, Map<String, ToolCallModeType> modes,
      ToolCallModeType defaultMode) {
    return new OllamaProperties(OllamaTestSupport.MODEL, baseUrl,
        new OllamaProperties.Context(NUM_CTX), modes, defaultMode,
        new OllamaProperties.Knowledge(EMBEDDING_MODEL, 32, "", ""));
  }
}
