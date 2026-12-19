package dev.localllm.harness.application.fixture;

import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.out.EnvironmentProvidersPort;

/**
 * Fixed providers of the environment with their keys.
 */
public final class FakeEnvironmentProvidersPort implements EnvironmentProvidersPort {

  /** Local Ollama of the environment, without a key. */
  public static final ProviderDefinition OLLAMA = new ProviderDefinition(ProviderId.OLLAMA,
      "Ollama", ProviderKind.OLLAMA, null, URI.create("http://localhost:11434"), "qwen3.5:27b",
      List.of(), Map.of(), null, Map.of(), ProviderSource.ENVIRONMENT, null);

  /** Claude API of the environment. */
  public static final ProviderDefinition ANTHROPIC = new ProviderDefinition(ProviderId.ANTHROPIC,
      "Claude API", ProviderKind.ANTHROPIC, null, URI.create("https://api.anthropic.com"),
      "claude-opus-5-5", List.of(), Map.of(), null, Map.of(), ProviderSource.ENVIRONMENT, null);

  private final List<ProviderDefinition> definitions;
  private final Map<ProviderId, Secret> secrets = new HashMap<>();

  /**
   * Creates the environment.
   *
   * @param definitions providers of the environment
   */
  public FakeEnvironmentProvidersPort(ProviderDefinition... definitions) {
    this.definitions = List.of(definitions);
  }

  /**
   * Sets the key of a provider, as an environment variable would.
   *
   * @param provider id of the provider
   * @param secret the key
   * @return this environment
   */
  public FakeEnvironmentProvidersPort withSecret(ProviderId provider, Secret secret) {
    secrets.put(provider, secret);
    return this;
  }

  @Override
  public List<ProviderDefinition> findAll() {
    return definitions;
  }

  @Override
  public Optional<Secret> findSecret(ProviderId provider) {
    return Optional.ofNullable(secrets.get(provider));
  }
}
