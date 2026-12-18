package dev.localllm.harness.adapter.ollama;

import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClientException;

import dev.localllm.harness.adapter.ollama.dto.OllamaRunningModels;
import dev.localllm.harness.application.model.ProviderModel;

/**
 * Reads the context window of a loaded model from {@code GET /api/ps}.
 *
 * <p>The window is fixed when Ollama loads a model; a different {@code num_ctx} in later requests
 * does not reload it (observed on the MLX runner). For a model that is not loaded or a server
 * that cannot be asked, the window configured for the model is used, and for a model without one
 * the fallback of the provider, by default {@code harness.context.num-ctx}.
 */
public class OllamaContextBudgetAdapter {

  private static final Logger log = LoggerFactory.getLogger(OllamaContextBudgetAdapter.class);

  private final OllamaPsClient psClient;
  private final List<ProviderModel> configuredModels;
  private final int fallbackContextLength;

  /**
   * Creates the adapter.
   *
   * @param psClient client of {@code /api/ps}
   * @param configuredModels models of the provider configuration with their windows
   * @param fallbackContextLength window of a model nothing else tells about
   */
  public OllamaContextBudgetAdapter(OllamaPsClient psClient,
      List<ProviderModel> configuredModels, int fallbackContextLength) {
    this.psClient = psClient;
    this.configuredModels = List.copyOf(configuredModels);
    this.fallbackContextLength = fallbackContextLength;
  }

  /**
   * Returns the context window the model is loaded with, or the configured one if it is not
   * loaded.
   *
   * @param model model tag
   * @return context window in tokens
   */
  public int contextLength(String model) {
    try {
      return psClient.runningModels().stream()
          .filter(loaded -> model.equals(loaded.name()))
          .map(OllamaRunningModels.RunningModel::contextLength)
          .filter(Objects::nonNull)
          .findFirst()
          .orElseGet(() -> configuredContextLength(model));
    } catch (RestClientException e) {
      int configured = configuredContextLength(model);
      log.info("Cannot read loaded context of {}, using {}: {}", model, configured,
          e.getMessage());
      return configured;
    }
  }

  private int configuredContextLength(String model) {
    return configuredModels.stream()
        .filter(configured -> configured.name().equals(model))
        .map(ProviderModel::contextLength)
        .filter(Objects::nonNull)
        .findFirst()
        .orElse(fallbackContextLength);
  }
}
