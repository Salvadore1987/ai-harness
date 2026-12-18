package dev.localllm.harness.adapter.anthropic;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import org.springframework.stereotype.Component;

import dev.localllm.harness.adapter.anthropic.config.AnthropicProperties;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;

/**
 * The Anthropic provider: Claude chat, the models of the account and their input windows.
 *
 * <p>The provider is available when an API key is set; whether the API accepts the key is found
 * out on the first request.
 */
@Component
public class AnthropicProviderAdapters implements LlmProviderAdapters {

  private final AnthropicChatAdapter chatAdapter;
  private final AnthropicModelCatalogAdapter catalogAdapter;
  private final AnthropicContextBudgetAdapter contextBudgetAdapter;
  private final boolean available;
  private final String defaultModel;

  /**
   * Creates the provider.
   *
   * @param chatAdapter streams answers
   * @param catalogAdapter models of the account
   * @param contextBudgetAdapter input window of a model
   * @param properties Anthropic settings with the key and the start model
   */
  public AnthropicProviderAdapters(
      AnthropicChatAdapter chatAdapter,
      AnthropicModelCatalogAdapter catalogAdapter,
      AnthropicContextBudgetAdapter contextBudgetAdapter,
      AnthropicProperties properties) {
    this.chatAdapter = chatAdapter;
    this.catalogAdapter = catalogAdapter;
    this.contextBudgetAdapter = contextBudgetAdapter;
    this.available = !properties.apiKey().isBlank();
    this.defaultModel = properties.model();
  }

  @Override
  public ProviderId provider() {
    return ProviderId.ANTHROPIC;
  }

  @Override
  public ProviderKind kind() {
    return ProviderKind.ANTHROPIC;
  }

  @Override
  public String displayName() {
    return "Claude API";
  }

  @Override
  public boolean isAvailable() {
    return available;
  }

  @Override
  public String defaultModel() {
    return defaultModel;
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
