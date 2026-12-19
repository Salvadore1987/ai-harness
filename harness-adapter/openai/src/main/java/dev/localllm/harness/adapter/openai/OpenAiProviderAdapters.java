package dev.localllm.harness.adapter.openai;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import com.openai.client.OpenAIClient;

import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;

/**
 * One OpenAI-compatible provider: chat, the models of the API and their context windows.
 *
 * <p>The provider is available when it has an API key or its preset needs none; whether the API
 * accepts the key is found out on the first request.
 */
public class OpenAiProviderAdapters implements LlmProviderAdapters {

  private final ProviderDefinition definition;
  private final boolean available;
  private final OpenAIClient client;
  private final OpenAiChatAdapter chatAdapter;
  private final OpenAiModelCatalogAdapter catalogAdapter;
  private final OpenAiContextBudgetAdapter contextBudgetAdapter;

  /**
   * Creates the provider.
   *
   * @param definition configuration of the provider
   * @param available whether it has the key it needs
   * @param client API client, closed with the provider
   * @param chatAdapter streams answers
   * @param catalogAdapter models of the API
   * @param contextBudgetAdapter context window of a model
   */
  public OpenAiProviderAdapters(
      ProviderDefinition definition,
      boolean available,
      OpenAIClient client,
      OpenAiChatAdapter chatAdapter,
      OpenAiModelCatalogAdapter catalogAdapter,
      OpenAiContextBudgetAdapter contextBudgetAdapter) {
    this.definition = definition;
    this.available = available;
    this.client = client;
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
    return ProviderKind.OPENAI_COMPATIBLE;
  }

  @Override
  public String displayName() {
    return definition.displayName();
  }

  @Override
  public boolean isAvailable() {
    return available;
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

  @Override
  public void close() {
    client.close();
  }
}
