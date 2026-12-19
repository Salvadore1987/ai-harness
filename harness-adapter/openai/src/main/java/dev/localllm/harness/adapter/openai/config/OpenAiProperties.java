package dev.localllm.harness.adapter.openai.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Defaults of every OpenAI-compatible provider, bound from {@code harness.openai.*}. The providers
 * themselves, with their keys, addresses and models, are configured in the application.
 *
 * @param maxTokens upper limit of the output tokens of one answer; {@code 0} sends none, so that
 *     the limit of the model applies, because a limit above it is refused by some APIs
 * @param reasoningEffort how thoroughly a model marked as reasoning thinks
 * @param fallbackContextLength context window of a model that neither the API nor the provider
 *     configuration tells about
 */
@ConfigurationProperties("harness.openai")
@Validated
public record OpenAiProperties(
    @Min(0) int maxTokens,
    @NotNull ReasoningEffort reasoningEffort,
    @Min(1024) int fallbackContextLength) {

  /**
   * Values of {@code reasoning_effort} that OpenAI-compatible APIs commonly accept.
   */
  public enum ReasoningEffort {
    /** Fastest answers with little reasoning. */
    LOW,
    /** Default of most reasoning models. */
    MEDIUM,
    /** Most thorough reasoning. */
    HIGH
  }
}
