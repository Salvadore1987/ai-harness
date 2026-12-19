package dev.localllm.harness.adapter.anthropic;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import com.anthropic.client.AnthropicClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.localllm.harness.application.model.ProviderModel;

/**
 * Reads the context window of a Claude model from {@code max_input_tokens} of the Models API.
 *
 * <p>The window of a model does not change during a run, so each answer is cached. When the API
 * cannot be asked or does not report the window, the window configured for the model is used, and
 * for a model without one the fallback of the provider; the model is asked again next time.
 */
public class AnthropicContextBudgetAdapter {

  private static final Logger log = LoggerFactory.getLogger(AnthropicContextBudgetAdapter.class);

  private final AnthropicClient client;
  private final List<ProviderModel> configuredModels;
  private final int fallbackContextLength;
  private final Map<String, Integer> contextLengths = new ConcurrentHashMap<>();

  /**
   * Creates the adapter.
   *
   * @param client Claude API client
   * @param configuredModels models of the provider configuration with their windows
   * @param fallbackContextLength window of a model nothing else tells about
   */
  public AnthropicContextBudgetAdapter(AnthropicClient client,
      List<ProviderModel> configuredModels, int fallbackContextLength) {
    this.client = client;
    this.configuredModels = List.copyOf(configuredModels);
    this.fallbackContextLength = fallbackContextLength;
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
        .orElseGet(() -> configuredContextLength(model));
  }

  private int configuredContextLength(String model) {
    return configuredModels.stream()
        .filter(configured -> configured.name().equals(model))
        .map(ProviderModel::contextLength)
        .filter(Objects::nonNull)
        .findFirst()
        .orElse(fallbackContextLength);
  }

  private Optional<Integer> reportedContextLength(String model) {
    try {
      Optional<Integer> reported = client.models().retrieve(model).maxInputTokens()
          .map(tokens -> (int) Math.min(tokens, Integer.MAX_VALUE));
      if (reported.isEmpty()) {
        log.info("Claude API reports no input window of {}, using the configured one", model);
      }
      return reported;
    } catch (RuntimeException e) {
      log.info("Cannot read the input window of {}, using the configured one: {}", model,
          e.getMessage());
      return Optional.empty();
    }
  }
}
