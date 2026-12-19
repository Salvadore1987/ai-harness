package dev.localllm.harness.adapter.openai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.openai.client.OpenAIClient;
import com.openai.models.models.Model;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.localllm.harness.adapter.openai.mapper.ModelInfoOpenAiMapper;
import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.model.ProviderModel;

/**
 * Reads the models of an OpenAI-compatible API from {@code GET /models}.
 *
 * <p>Some APIs have no such endpoint or list only part of their models. When the list cannot be
 * read for such a reason, the models of the provider configuration and its default model are
 * returned instead; a rejected key or an unreachable API is still reported. A model the API does
 * not list but the configuration names can be used too.
 */
public class OpenAiModelCatalogAdapter {

  private static final Logger log = LoggerFactory.getLogger(OpenAiModelCatalogAdapter.class);

  private final OpenAIClient client;
  private final Map<String, ProviderModel> configuredModels = new LinkedHashMap<>();
  private final ModelInfoOpenAiMapper mapper;
  private final OpenAiErrorTranslator errorTranslator;

  /**
   * Creates the adapter.
   *
   * @param client API client
   * @param configuredModels models of the provider configuration
   * @param defaultModel model a new session starts with
   * @param mapper converts API models into model descriptions
   * @param errorTranslator translates SDK failures
   */
  public OpenAiModelCatalogAdapter(
      OpenAIClient client,
      List<ProviderModel> configuredModels,
      String defaultModel,
      ModelInfoOpenAiMapper mapper,
      OpenAiErrorTranslator errorTranslator) {
    this.client = client;
    configuredModels.forEach(model -> this.configuredModels.put(model.name(), model));
    this.configuredModels.putIfAbsent(defaultModel, new ProviderModel(defaultModel, null, false));
    this.mapper = mapper;
    this.errorTranslator = errorTranslator;
  }

  /**
   * Returns the models of the API, following the pages of the list.
   *
   * @return models in the order of the API, or the configured models if the API has no list
   */
  public List<ModelInfo> listModels() {
    try {
      List<ModelInfo> models = new ArrayList<>();
      for (Model model : client.models().list().autoPager()) {
        model.id().ifPresent(id -> models.add(mapper.toModelInfo(id, isReasoning(id))));
      }
      return models;
    } catch (RuntimeException e) {
      if (errorTranslator.isProviderFailure(e)) {
        throw errorTranslator.translateRequestFailure(e);
      }
      log.info("Cannot list the models of the API, using the configured ones: {}",
          e.getMessage());
      return configuredModels.values().stream()
          .map(model -> mapper.toModelInfo(model.name(), model.reasoning()))
          .toList();
    }
  }

  /**
   * Looks up one model among those of the API and of the configuration.
   *
   * @param name model id
   * @return the model, or empty if neither the API nor the configuration knows it
   */
  public Optional<ModelInfo> findModel(String name) {
    Optional<ModelInfo> listed = listModels().stream()
        .filter(model -> model.name().equals(name))
        .findFirst();
    if (listed.isPresent()) {
      return listed;
    }
    ProviderModel configured = configuredModels.get(name);
    return configured == null
        ? Optional.empty()
        : Optional.of(mapper.toModelInfo(configured.name(), configured.reasoning()));
  }

  private boolean isReasoning(String name) {
    ProviderModel configured = configuredModels.get(name);
    return configured != null && configured.reasoning();
  }
}
