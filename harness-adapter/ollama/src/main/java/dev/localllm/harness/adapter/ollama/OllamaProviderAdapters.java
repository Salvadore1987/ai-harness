package dev.localllm.harness.adapter.ollama;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;

/**
 * One Ollama provider: chat, installed models and loaded context windows of its server.
 *
 * <p>Ollama is always available; whether the server answers is found out on the first request.
 */
public class OllamaProviderAdapters implements LlmProviderAdapters {

  private final ProviderDefinition definition;
  private final OllamaChatAdapter chatAdapter;
  private final OllamaModelCatalogAdapter catalogAdapter;
  private final OllamaContextBudgetAdapter contextBudgetAdapter;

  /**
   * Creates the provider.
   *
   * @param definition configuration of the provider
   * @param chatAdapter streams answers
   * @param catalogAdapter installed models
   * @param contextBudgetAdapter context window of loaded models
   */
  public OllamaProviderAdapters(
      ProviderDefinition definition,
      OllamaChatAdapter chatAdapter,
      OllamaModelCatalogAdapter catalogAdapter,
      OllamaContextBudgetAdapter contextBudgetAdapter) {
    this.definition = definition;
    this.chatAdapter = chatAdapter;
    this.catalogAdapter = catalogAdapter;
    this.contextBudgetAdapter = contextBudgetAdapter;
  }

  @Override
  public ProviderId provider() {
    return definition.provider();
  }

  @Override
  public ProviderKind kind() {
    return ProviderKind.OLLAMA;
  }

  @Override
  public String displayName() {
    return definition.displayName();
  }

  @Override
  public boolean isAvailable() {
    return true;
  }

  @Override
  public String defaultModel() {
    return definition.defaultModel();
  }

  @Override
  public ChatCompletion stream(ChatRequest request, Consumer<ChatChunk> chunkConsumer) {
    return chatAdapter.stream(request, chunkConsumer);
  }

  @Override
  public void cancelActive() {
    chatAdapter.cancelActive();
  }

  @Override
  public List<ModelInfo> listModels() {
    return catalogAdapter.listModels();
  }

  @Override
  public Optional<ModelInfo> findModel(String name) {
    return catalogAdapter.findModel(name);
  }

  @Override
  public int contextLength(String model) {
    return contextBudgetAdapter.contextLength(model);
  }
}
