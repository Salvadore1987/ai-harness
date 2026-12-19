package dev.localllm.harness.infrastructure.out.provider;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.fixture.FakeEnvironmentProvidersPort;
import dev.localllm.harness.application.fixture.FakeLlmProviderFactory;
import dev.localllm.harness.application.fixture.FakeProviderPresetPort;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderPreset;
import dev.localllm.harness.application.model.Secret;

import static org.assertj.core.api.Assertions.assertThat;

class ModuleProviderAdaptersTest {

  private static final String ENV_KEY = "sk-ant-env-5678envk";

  private final LlmProviderFactories factories = new LlmProviderFactories(List.of(
      new FakeLlmProviderFactory(ProviderKind.ANTHROPIC, FakeProviderPresetPort.CLAUDE)
          .withEnvironment(FakeEnvironmentProvidersPort.ANTHROPIC, Secret.of(ENV_KEY)),
      new FakeLlmProviderFactory(ProviderKind.OLLAMA, FakeProviderPresetPort.REMOTE_OLLAMA)
          .withEnvironment(FakeEnvironmentProvidersPort.OLLAMA, null)));

  @Test
  void findAll_PresetsOfEveryModule_ComeInTheOrderOfTheKinds() {
    // Arrange
    ModuleProviderPresetAdapter presets = new ModuleProviderPresetAdapter(factories);

    // Act
    List<ProviderPreset> result = presets.findAll();

    // Assert
    assertThat(result).containsExactly(
        FakeProviderPresetPort.REMOTE_OLLAMA, FakeProviderPresetPort.CLAUDE);
  }

  @Test
  void findAll_EnvironmentProvidersOfEveryModule_AreListed() {
    // Arrange
    ModuleEnvironmentProvidersAdapter environment =
        new ModuleEnvironmentProvidersAdapter(factories);

    // Act
    List<ProviderDefinition> result = environment.findAll();

    // Assert
    assertThat(result).containsExactly(
        FakeEnvironmentProvidersPort.OLLAMA, FakeEnvironmentProvidersPort.ANTHROPIC);
  }

  @Test
  void findSecret_OfEnvironmentProviders_ComesFromTheirModule() {
    // Arrange
    ModuleEnvironmentProvidersAdapter environment =
        new ModuleEnvironmentProvidersAdapter(factories);

    // Act & Assert
    assertThat(environment.findSecret(ProviderId.ANTHROPIC)).hasValueSatisfying(
        secret -> assertThat(secret.reveal()).isEqualTo(ENV_KEY));
    assertThat(environment.findSecret(ProviderId.OLLAMA)).isEmpty();
    assertThat(environment.findSecret(new ProviderId("claude-work"))).isEmpty();
  }
}
