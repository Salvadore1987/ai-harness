package dev.localllm.harness.adapter.ollama.config;

import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Ollama settings bound from {@code harness.*}, next to the provider-neutral
 * {@code HarnessProperties} of the same prefix.
 *
 * @param model model a new Ollama session starts with
 * @param ollamaBaseUrl address of the Ollama server, also used in error messages
 * @param context context window requested from Ollama
 * @param toolCallModes tool call mode by model name prefix; the longest matching prefix wins
 * @param defaultToolCallMode tool call mode of models no prefix matches
 * @param knowledge embedding model of the knowledge base
 */
@ConfigurationProperties("harness")
@Validated
public record OllamaProperties(
    @NotBlank String model,
    @NotBlank String ollamaBaseUrl,
    @NotNull @Valid Context context,
    @NotNull Map<String, ToolCallModeType> toolCallModes,
    @NotNull ToolCallModeType defaultToolCallMode,
    @NotNull @Valid Knowledge knowledge) {

  /**
   * Context window requested from Ollama.
   *
   * @param numCtx context window requested from Ollama; used when the loaded size is unknown
   */
  public record Context(@Min(1024) int numCtx) {
  }

  /**
   * Embedding model of the knowledge base, served by the Ollama of {@code ollama-base-url}.
   *
   * @param embeddingModel model that embeds documents and queries
   * @param batchSize documents sent in one {@code /api/embed} request
   * @param documentPrefix text put before every document; empty for none
   * @param queryInstruction text put before every query; empty for none
   */
  public record Knowledge(@NotBlank String embeddingModel, @Min(1) int batchSize,
      @NotNull String documentPrefix, @NotNull String queryInstruction) {
  }

  /**
   * How tools are offered to a model and how its calls are read.
   */
  public enum ToolCallModeType {
    /** Native tool calling: {@code tools} in the request, {@code tool_calls} in the answer. */
    NATIVE,
    /** Tools described in the system prompt, calls written as a {@code ```tool} block. */
    TEXT_JSON
  }
}
