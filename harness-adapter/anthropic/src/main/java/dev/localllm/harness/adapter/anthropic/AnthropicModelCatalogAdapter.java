package dev.localllm.harness.adapter.anthropic;

import java.util.List;
import java.util.Optional;

import com.anthropic.client.AnthropicClient;
import org.springframework.stereotype.Component;

import dev.localllm.harness.adapter.anthropic.mapper.ModelInfoAnthropicMapper;
import dev.localllm.harness.application.model.ModelInfo;

/**
 * Reads the Claude models of the account from the Models API ({@code GET /v1/models}).
 */
@Component
public class AnthropicModelCatalogAdapter {

  private final AnthropicClient client;
  private final ModelInfoAnthropicMapper mapper;
  private final AnthropicErrorTranslator errorTranslator;

  /**
   * Creates the adapter.
   *
   * @param client Claude API client
   * @param mapper converts API models into model descriptions
   * @param errorTranslator translates SDK failures
   */
  public AnthropicModelCatalogAdapter(
      AnthropicClient client,
      ModelInfoAnthropicMapper mapper,
      AnthropicErrorTranslator errorTranslator) {
    this.client = client;
    this.mapper = mapper;
    this.errorTranslator = errorTranslator;
  }

  /**
   * Returns all models of the account, following the pages of the list.
   *
   * @return models with their capabilities, newest first as the API sorts them
   */
  public List<ModelInfo> listModels() {
    try {
      return client.models().list().autoPager().stream()
          .map(mapper::toModelInfo)
          .toList();
    } catch (RuntimeException e) {
      throw errorTranslator.translateRequestFailure(e);
    }
  }

  /**
   * Looks up one model.
   *
   * @param name model id or alias
   * @return the model, or empty if the API does not know it
   */
  public Optional<ModelInfo> findModel(String name) {
    try {
      return Optional.of(mapper.toModelInfo(client.models().retrieve(name)));
    } catch (RuntimeException e) {
      if (errorTranslator.isNotFound(e)) {
        return Optional.empty();
      }
      throw errorTranslator.translateRequestFailure(e);
    }
  }
}
