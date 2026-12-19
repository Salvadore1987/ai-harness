package dev.localllm.harness.adapter.openai;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import com.openai.client.OpenAIClient;
import com.openai.models.models.Model;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.localllm.harness.adapter.openai.mapper.ModelInfoOpenAiMapper;
import dev.localllm.harness.application.model.ProviderModel;

/**
 * Finds the context window of a model of an OpenAI-compatible API.
 *
 * <p>The protocol does not standardize the window, so it is taken from the first source that
 * tells: a field of the model in {@code GET /models} ({@code context_length},
 * {@code context_window} or {@code max_input_tokens}), the window configured for the model, the
 * fallback of the provider. A window reported by the API does not change during a run and is
 * cached; otherwise the API is asked again next time.
 */
public class OpenAiContextBudgetAdapter {

  private static final Logger log = LoggerFactory.getLogger(OpenAiContextBudgetAdapter.class);

  private final OpenAIClient client;
  private final ModelInfoOpenAiMapper mapper;
  private final List<ProviderModel> configuredModels;
  private final int fallbackContextLength;
  private final Map<String, Integer> contextLengths = new ConcurrentHashMap<>();

  /**
   * Creates the adapter.
   *
   * @param client API client
   * @param mapper reads the window fields of a model
   * @param configuredModels models of the provider configuration with their windows
   * @param fallbackContextLength window of a model nothing else tells about
   */
  public OpenAiContextBudgetAdapter(OpenAIClient client, ModelInfoOpenAiMapper mapper,
      List<ProviderModel> configuredModels, int fallbackContextLength) {
    this.client = client;
    this.mapper = mapper;
    this.configuredModels = List.copyOf(configuredModels);
    this.fallbackContextLength = fallbackContextLength;
  }

  /**
   * Returns the context window of the model.
   *
   * @param model model id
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
      for (Model listed : client.models().list().autoPager()) {
        if (listed.id().filter(model::equals).isPresent()) {
          return mapper.toContextLength(listed);
        }
      }
      return Optional.empty();
    } catch (RuntimeException e) {
      log.info("Cannot read the context window of {}, using the configured one: {}", model,
          e.getMessage());
      return Optional.empty();
    }
  }
}
