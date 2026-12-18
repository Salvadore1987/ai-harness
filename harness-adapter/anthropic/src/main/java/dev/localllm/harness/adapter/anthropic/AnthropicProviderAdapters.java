package dev.localllm.harness.adapter.anthropic;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import com.anthropic.client.AnthropicClient;

import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;

/**
 * One Claude API provider: chat, the models of the account and their input windows.
 *
 * <p>The provider is available when it has an API key; whether the API accepts the key is found
 * out on the first request.
 */
public class AnthropicProviderAdapters implements LlmProviderAdapters {

  private final ProviderDefinition definition;
  private final boolean available;
  private final AnthropicClient client;
  private final AnthropicChatAdapter chatAdapter;
  private final AnthropicModelCatalogAdapter catalogAdapter;
  private final AnthropicContextBudgetAdapter contextBudgetAdapter;

  /**
   * Creates the provider.
   *
   * @param definition configuration of the provider
   * @param available whether it has an API key
   * @param client Claude API client, closed with the provider
   * @param chatAdapter streams answers
   * @param catalogAdapter models of the account
   * @param contextBudgetAdapter input window of a model
   */
  public AnthropicProviderAdapters(
      ProviderDefinition definition,
      boolean available,
      AnthropicClient client,
      AnthropicChatAdapter chatAdapter,
      AnthropicModelCatalogAdapter catalogAdapter,
      AnthropicContextBudgetAdapter contextBudgetAdapter) {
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
    return ProviderKind.ANTHROPIC;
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
