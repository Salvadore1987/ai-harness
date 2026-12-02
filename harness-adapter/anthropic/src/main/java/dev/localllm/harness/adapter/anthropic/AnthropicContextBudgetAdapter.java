package dev.localllm.harness.adapter.anthropic;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import com.anthropic.client.AnthropicClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.localllm.harness.adapter.anthropic.config.AnthropicProperties;

/**
 * Reads the context window of a Claude model from {@code max_input_tokens} of the Models API.
 *
 * <p>The window of a model does not change during a run, so each answer is cached. When the API
 * cannot be asked or does not report the window, the configured fallback is used and the model
 * is asked again next time.
 */
@Component
public class AnthropicContextBudgetAdapter {

  private static final Logger log = LoggerFactory.getLogger(AnthropicContextBudgetAdapter.class);

  private final AnthropicClient client;
  private final int fallbackContextLength;
  private final Map<String, Integer> contextLengths = new ConcurrentHashMap<>();

  /**
   * Creates the adapter.
   *
   * @param client Claude API client
   * @param properties Anthropic settings with the fallback window
   */
  public AnthropicContextBudgetAdapter(AnthropicClient client, AnthropicProperties properties) {
    this.client = client;
    this.fallbackContextLength = properties.fallbackContextLength();
  }

  /**
   * Returns the input window of the model.
   *
   * @param model model id or alias
   * @return context window in tokens
   */
  public int contextLength(String model) {
    Integer cached = contextLengths.get(model);
    if (cached != null) {
      return cached;
    }
    return reportedContextLength(model)
        .map(length -> {
          contextLengths.put(model, length);
          return length;
        })
        .orElse(fallbackContextLength);
  }

  private Optional<Integer> reportedContextLength(String model) {
    try {
      Optional<Integer> reported = client.models().retrieve(model).maxInputTokens()
          .map(tokens -> (int) Math.min(tokens, Integer.MAX_VALUE));
      if (reported.isEmpty()) {
        log.info("Claude API reports no input window of {}, using {}", model,
            fallbackContextLength);
      }
      return reported;
    } catch (RuntimeException e) {
      log.info("Cannot read the input window of {}, using {}: {}", model, fallbackContextLength,
          e.getMessage());
      return Optional.empty();
    }
  }
}
