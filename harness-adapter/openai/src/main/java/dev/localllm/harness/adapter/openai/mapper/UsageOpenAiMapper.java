package dev.localllm.harness.adapter.openai.mapper;

import com.openai.models.completions.CompletionUsage;
import org.mapstruct.Mapper;

import dev.localllm.harness.application.model.TokenUsage;

/**
 * Converts the token counters of a streamed answer, sent in its last chunk when the request asks
 * for {@code stream_options.include_usage}.
 */
@Mapper
public interface UsageOpenAiMapper {

  /**
   * Converts the counters.
   *
   * @param usage counters of the answer; the completion includes the reasoning tokens
   * @return token counters, zero for a counter the API left out
   */
  default TokenUsage toTokenUsage(CompletionUsage usage) {
    return new TokenUsage(
        Math.toIntExact(usage.promptTokens().orElse(0L)),
        Math.toIntExact(usage.completionTokens().orElse(0L)));
  }
}
