package dev.localllm.harness.application.fixture;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderPreset;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.out.LlmProviderFactory;

/**
 * Factory of one kind that creates {@link FakeLlmProviderAdapters} and records what it created.
 *
 * <p>A created provider is available when it has a key or is of kind Ollama, knows the default
 * model of its configuration and has a context window of {@value #CONTEXT_LENGTH} tokens.
 */
public final class FakeLlmProviderFactory implements LlmProviderFactory {

  /** Context window of every created provider. */
  public static final int CONTEXT_LENGTH = 65_536;

  private final ProviderKind kind;
  private final List<ProviderPreset> presets;
  private final List<Created> created = new ArrayList<>();
  private @Nullable ProviderDefinition environmentProvider;
  private @Nullable Secret environmentSecret;
  private @Nullable RuntimeException failure;
  private Function<FakeLlmProviderAdapters, FakeLlmProviderAdapters> customizer =
      Function.identity();

  /**
   * Creates the factory.
   *
   * @param kind kind it serves
   * @param presets its presets
   */
  public FakeLlmProviderFactory(ProviderKind kind, ProviderPreset... presets) {
    this.kind = kind;
    this.presets = List.of(presets);
  }

  /**
   * Offers a provider of the environment.
   *
   * @param definition the provider
   * @param secret its key; {@code null} for none
   * @return this factory
   */
  public FakeLlmProviderFactory withEnvironment(
      ProviderDefinition definition, @Nullable Secret secret) {
    this.environmentProvider = definition;
    this.environmentSecret = secret;
    return this;
  }

  /**
   * Makes the following {@link #create} calls fail.
   *
   * @param exception what they throw
   * @return this factory
   */
  public FakeLlmProviderFactory failWith(RuntimeException exception) {
    this.failure = exception;
    return this;
  }

  /**
   * Scripts every provider created from now on.
   *
   * @param script changes a new provider, for example its answers
   * @return this factory
   */
  public FakeLlmProviderFactory scripting(
      Function<FakeLlmProviderAdapters, FakeLlmProviderAdapters> script) {
    this.customizer = script;
    return this;
  }

  /**
   * Returns the providers created so far.
   *
   * @return creations in order
   */
  public List<Created> created() {
    return List.copyOf(created);
  }

  @Override
  public ProviderKind kind() {
    return kind;
  }

  @Override
  public List<ProviderPreset> presets() {
    return presets;
  }

  @Override
  public Optional<ProviderDefinition> environmentProvider() {
    return Optional.ofNullable(environmentProvider);
  }

  @Override
  public Optional<Secret> environmentSecret() {
    return Optional.ofNullable(environmentSecret);
  }

  @Override
  public FakeLlmProviderAdapters create(ProviderDefinition definition, Optional<Secret> apiKey) {
    RuntimeException toThrow = failure;
    if (toThrow != null) {
      throw toThrow;
    }
    FakeLlmProviderAdapters adapters = customizer.apply(new FakeLlmProviderAdapters(
        definition.provider(), apiKey.isPresent() || kind == ProviderKind.OLLAMA,
        definition.defaultModel(), CONTEXT_LENGTH,
        new ModelInfo(definition.defaultModel(), "", "", Set.of())).ofKind(kind));
    created.add(new Created(definition, apiKey.map(Secret::reveal).orElse(null), adapters));
    return adapters;
  }

  /**
   * One provider the factory created.
   *
   * @param definition its configuration
   * @param apiKey the key it got; {@code null} for none
   * @param adapters the provider
   */
  public record Created(
      ProviderDefinition definition, @Nullable String apiKey, FakeLlmProviderAdapters adapters) {
  }
}
