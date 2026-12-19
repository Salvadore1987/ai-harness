package dev.localllm.harness.infrastructure.out.provider;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.AgentEngineFailedException;
import dev.localllm.harness.application.exception.AgentEngineUnavailableException;
import dev.localllm.harness.application.exception.HarnessException;
import dev.localllm.harness.application.exception.LlmUnavailableException;
import dev.localllm.harness.application.exception.ModelNotFoundException;
import dev.localllm.harness.application.exception.ProviderConnectionException;
import dev.localllm.harness.application.exception.ProviderConnectionException.Reason;
import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderTestOutcome;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;
import dev.localllm.harness.application.port.out.LlmProviderFactory;
import dev.localllm.harness.application.port.out.ProviderConnectionPort;

/**
 * Tries a configuration through a provider created only for the check and closed after it: lists
 * the models and asks the default model for a one-word answer, without tools or thinking.
 */
@Component
public class FactoryProviderConnectionAdapter implements ProviderConnectionPort {

  /** Request sent to the default model; short, so that the check costs almost nothing. */
  static final String PROMPT = "Reply with the single word OK.";

  private final LlmProviderFactories factories;

  /**
   * Creates the adapter.
   *
   * @param factories factories of the provider modules
   */
  public FactoryProviderConnectionAdapter(LlmProviderFactories factories) {
    this.factories = factories;
  }

  @Override
  public ProviderTestOutcome test(ProviderDefinition definition, @Nullable Secret secret) {
    LlmProviderFactory factory = factories.find(definition.kind())
        .orElseThrow(() -> new ProviderConnectionException(definition.provider(), Reason.FAILED,
            "no module of this harness serves kind " + definition.kind(), null));
    try (LlmProviderAdapters provider = factory.create(definition, Optional.ofNullable(secret))) {
      List<String> models = provider.listModels().stream().map(ModelInfo::name).toList();
      ChatCompletion answer = provider.stream(new ChatRequest(definition.provider(),
          definition.defaultModel(), List.of(new ChatMessage(Role.USER, PROMPT)), false),
          chunk -> { });
      return new ProviderTestOutcome(models, answer.content().strip());
    } catch (HarnessException e) {
      throw translate(definition, e);
    }
  }

  private static ProviderConnectionException translate(
      ProviderDefinition definition, HarnessException error) {
    if (error instanceof LlmUnavailableException unreachable) {
      return new ProviderConnectionException(definition.provider(), Reason.UNREACHABLE,
          "not reachable at " + unreachable.getBaseUrl(), error);
    }
    if (error instanceof ProviderUnavailableException unavailable
        && unavailable.getReason() == ProviderUnavailableException.Reason.CREDENTIALS_REJECTED) {
      return new ProviderConnectionException(definition.provider(),
          Reason.CREDENTIALS_REJECTED, "the API key was rejected", error);
    }
    if (error instanceof ModelNotFoundException missing) {
      return new ProviderConnectionException(definition.provider(), Reason.MODEL_NOT_FOUND,
          "model " + missing.getModel() + " is not offered", error);
    }
    if (error instanceof AgentEngineUnavailableException engine) {
      return new ProviderConnectionException(definition.provider(), Reason.FAILED,
          "the agent engine did not start: " + engine.getDetail(), error);
    }
    if (error instanceof AgentEngineFailedException engine) {
      return new ProviderConnectionException(definition.provider(), Reason.FAILED,
          "the trial turn failed: " + engine.getDetail(), error);
    }
    return new ProviderConnectionException(definition.provider(), Reason.FAILED,
        Objects.requireNonNullElse(error.getMessage(), "the provider answered with an error"),
        error);
  }
}
