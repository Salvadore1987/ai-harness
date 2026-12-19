package dev.localllm.harness.application.port.out;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ProviderCapabilities;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ModelInfo;

/**
 * Everything the harness needs from one LLM provider: chat, models, context window and whether
 * the provider can be used.
 *
 * <p>A provider module creates an implementation for every configured provider of its kind
 * through its {@link LlmProviderFactory}. The adapters of {@link ChatModelPort},
 * {@link ModelCatalogPort}, {@link ContextBudgetPort} and {@link ProviderCatalogPort} route every
 * call to the implementation of the requested provider, so the methods here take no provider.
 */
public interface LlmProviderAdapters extends AutoCloseable {

  /**
   * The provider these adapters serve.
   *
   * @return provider
   */
  ProviderId provider();

  /**
   * Protocol the provider speaks.
   *
   * @return kind
   */
  ProviderKind kind();

  /**
   * Name of the provider for people, such as {@code Claude API}.
   *
   * @return display name
   */
  String displayName();

  /**
   * Whether requests can be sent to the provider in this run, for example whether its API key
   * is set.
   *
   * @return availability
   */
  boolean isAvailable();

  /**
   * Model a new session of this provider starts with.
   *
   * @return model name
   */
  String defaultModel();

  /**
   * How the harness runs the turns of this provider.
   *
   * @return capabilities; {@link ProviderCapabilities#AGENT_ENGINE} only together with an
   *     {@link #agentEngine()}
   */
  default ProviderCapabilities capabilities() {
    return ProviderCapabilities.STANDARD;
  }

  /**
   * Engine that runs whole turns of this provider, for a provider that drives the agent loop
   * itself.
   *
   * @return the engine; empty if the harness runs the turns itself
   */
  default Optional<AgentEnginePort> agentEngine() {
    return Optional.empty();
  }

  /**
   * Generates the next assistant message, as {@link ChatModelPort#stream}.
   *
   * @param request model, history and thinking flag
   * @param chunkConsumer receives every thinking and content fragment as it arrives
   * @return the outcome of the turn
   */
  ChatCompletion stream(ChatRequest request, Consumer<ChatChunk> chunkConsumer);

  /**
   * Cancels the stream of this provider that is currently running, if any.
   */
  void cancelActive();

  /**
   * Returns all models of the provider.
   *
   * @return models with their capabilities
   */
  List<ModelInfo> listModels();

  /**
   * Looks up one model of the provider.
   *
   * @param name model name
   * @return the model, or empty if the provider does not offer it
   */
  Optional<ModelInfo> findModel(String name);

  /**
   * Returns the context window of a model.
   *
   * @param model model name
   * @return context window in tokens
   */
  int contextLength(String model);

  /**
   * Releases the clients of the provider once it has been replaced and its last turn has ended.
   * Nothing is sent to the provider afterwards.
   */
  @Override
  default void close() {
  }
}
