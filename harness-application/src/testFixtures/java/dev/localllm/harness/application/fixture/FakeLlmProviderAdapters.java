package dev.localllm.harness.application.fixture;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ProviderCapabilities;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.port.out.AgentEnginePort;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;

/**
 * Provider adapters backed by a scripted chat model, a fixed model list and a fixed context
 * window.
 */
public final class FakeLlmProviderAdapters implements LlmProviderAdapters {

  private final ProviderId provider;
  private final boolean available;
  private final String defaultModel;
  private final FakeChatModelPort chatModel = new FakeChatModelPort();
  private final List<ModelInfo> models;
  private final int contextLength;
  private @Nullable ProviderKind kind;
  private @Nullable RuntimeException listFailure;
  private @Nullable FakeAgentEnginePort agentEngine;
  private int closeCount;

  /**
   * Creates the fake.
   *
   * @param provider provider served
   * @param available whether the provider can be used
   * @param defaultModel model a new session starts with
   * @param contextLength context window of every model
   * @param models models of the provider
   */
  public FakeLlmProviderAdapters(ProviderId provider, boolean available, String defaultModel,
      int contextLength, ModelInfo... models) {
    this.provider = provider;
    this.available = available;
    this.defaultModel = defaultModel;
    this.contextLength = contextLength;
    this.models = List.of(models);
  }

  /**
   * Speaks another protocol than the one its id suggests.
   *
   * @param ownKind kind of the provider
   * @return this fake
   */
  public FakeLlmProviderAdapters ofKind(ProviderKind ownKind) {
    this.kind = ownKind;
    return this;
  }

  /**
   * Makes the provider drive the agent loop with the given engine.
   *
   * @param engine engine of the provider
   * @return this fake
   */
  public FakeLlmProviderAdapters withAgentEngine(FakeAgentEnginePort engine) {
    this.agentEngine = engine;
    return this;
  }

  /**
   * Makes listing the models fail.
   *
   * @param failure exception thrown by {@link #listModels}
   * @return this fake
   */
  public FakeLlmProviderAdapters failListingWith(RuntimeException failure) {
    this.listFailure = failure;
    return this;
  }

  /**
   * Tells how often the provider was closed.
   *
   * @return number of {@link #close} calls
   */
  public int closeCount() {
    return closeCount;
  }

  /**
   * Scripted chat model that answers {@link #stream} and counts {@link #cancelActive} calls.
   *
   * @return chat model
   */
  public FakeChatModelPort chatModel() {
    return chatModel;
  }

  @Override
  public ProviderId provider() {
    return provider;
  }

  /**
   * Kind set by {@link #ofKind}, else that of a built-in provider: Anthropic for
   * {@code anthropic}, Ollama for any other id.
   *
   * @return kind
   */
  @Override
  public ProviderKind kind() {
    if (kind != null) {
      return kind;
    }
    return ProviderId.ANTHROPIC.equals(provider) ? ProviderKind.ANTHROPIC : ProviderKind.OLLAMA;
  }

  @Override
  public String displayName() {
    return provider.value();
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
    return chatModel.stream(request, chunkConsumer);
  }

  @Override
  public void cancelActive() {
    chatModel.cancelActive();
  }

  @Override
  public List<ModelInfo> listModels() {
    RuntimeException failure = listFailure;
    if (failure != null) {
      throw failure;
    }
    return models;
  }

  @Override
  public Optional<ModelInfo> findModel(String name) {
    return models.stream().filter(model -> model.name().equals(name)).findFirst();
  }

  @Override
  public int contextLength(String model) {
    return contextLength;
  }

  @Override
  public ProviderCapabilities capabilities() {
    return agentEngine == null ? ProviderCapabilities.STANDARD : ProviderCapabilities.AGENT_ENGINE;
  }

  @Override
  public Optional<AgentEnginePort> agentEngine() {
    return Optional.ofNullable(agentEngine);
  }

  @Override
  public void close() {
    closeCount++;
  }
}
