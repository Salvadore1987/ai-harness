package dev.localllm.harness.infrastructure.out.routing;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.fixture.FakeEnvironmentProvidersPort;
import dev.localllm.harness.application.fixture.FakeLlmProviderAdapters;
import dev.localllm.harness.application.fixture.FakeLlmProviderFactory;
import dev.localllm.harness.application.fixture.FakeLlmProviderFactory.Created;
import dev.localllm.harness.application.fixture.FakeProviderPresetPort;
import dev.localllm.harness.application.fixture.InMemoryProviderDefinitionPort;
import dev.localllm.harness.application.fixture.InMemorySecretStorePort;
import dev.localllm.harness.application.mapper.ProviderConfigurationMapper;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderSettings;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;
import dev.localllm.harness.application.service.ProviderConfigurations;
import dev.localllm.harness.infrastructure.out.provider.LlmProviderFactories;
import dev.localllm.harness.infrastructure.out.provider.ModuleEnvironmentProvidersAdapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LlmProviderRegistryTest {

  private static final ProviderId CLAUDE_WORK = new ProviderId("claude-work");
  private static final String WORK_KEY = "sk-ant-work-1234wxyz";
  private static final String ENV_KEY = "sk-ant-env-5678envk";

  private final InMemoryProviderDefinitionPort stored = new InMemoryProviderDefinitionPort();
  private final InMemorySecretStorePort secrets = new InMemorySecretStorePort();
  private final FakeLlmProviderFactory ollamaFactory = new FakeLlmProviderFactory(
      ProviderKind.OLLAMA).withEnvironment(FakeEnvironmentProvidersPort.OLLAMA, null);
  private final FakeLlmProviderFactory claudeFactory = new FakeLlmProviderFactory(
      ProviderKind.ANTHROPIC).withEnvironment(FakeEnvironmentProvidersPort.ANTHROPIC,
      Secret.of(ENV_KEY));

  @Test
  void all_OnFirstUse_CreatesStoredAndEnvironmentProvidersWithTheirKeysByKindThenId() {
    // Arrange
    storeClaudeWork("Claude at work", WORK_KEY);
    LlmProviderRegistry registry = registry(ollamaFactory, claudeFactory);

    // Act
    List<ProviderId> providers =
        registry.all().stream().map(LlmProviderAdapters::provider).toList();

    // Assert
    assertThat(providers).containsExactly(ProviderId.OLLAMA, ProviderId.ANTHROPIC, CLAUDE_WORK);
    assertThat(claudeFactory.created()).extracting(Created::apiKey)
        .containsExactlyInAnyOrder(ENV_KEY, WORK_KEY);
  }

  @Test
  void reload_BeforeFirstUse_CreatesNothing() {
    // Arrange
    LlmProviderRegistry registry = registry(ollamaFactory, claudeFactory);

    // Act
    registry.reload(CLAUDE_WORK);

    // Assert
    assertThat(ollamaFactory.created()).isEmpty();
    assertThat(claudeFactory.created()).isEmpty();
  }

  @Test
  void reload_ChangedProvider_ReplacesItAndClosesTheOldOne() {
    // Arrange
    storeClaudeWork("Claude at work", WORK_KEY);
    LlmProviderRegistry registry = registry(ollamaFactory, claudeFactory);
    FakeLlmProviderAdapters old = created(CLAUDE_WORK, registry);
    storeClaudeWork("Claude for research", "sk-ant-new-9999newk");

    // Act
    registry.reload(CLAUDE_WORK);

    // Assert
    assertThat(old.closeCount()).isEqualTo(1);
    assertThat(registry.all()).filteredOn(adapters -> adapters.provider().equals(CLAUDE_WORK))
        .singleElement()
        .satisfies(adapters -> assertThat(adapters).isNotSameAs(old));
    assertThat(claudeFactory.created()).last()
        .satisfies(created -> {
          assertThat(created.definition().displayName()).isEqualTo("Claude for research");
          assertThat(created.apiKey()).isEqualTo("sk-ant-new-9999newk");
        });
  }

  @Test
  void reload_DuringTurn_FinishesTheTurnOnTheOldProviderAndClosesItAfterwards() {
    // Arrange
    storeClaudeWork("Claude at work", WORK_KEY);
    claudeFactory.scripting(adapters -> {
      adapters.chatModel().respondWith(new ChatChunk.Content("answer"));
      return adapters;
    });
    LlmProviderRegistry registry = registry(ollamaFactory, claudeFactory);
    RoutingChatModelAdapter router = new RoutingChatModelAdapter(registry);
    FakeLlmProviderAdapters old = created(CLAUDE_WORK, registry);
    AtomicInteger closedDuringTurn = new AtomicInteger(-1);

    // Act
    router.stream(request(CLAUDE_WORK), chunk -> {
      registry.reload(CLAUDE_WORK);
      closedDuringTurn.set(old.closeCount());
    });
    router.stream(request(CLAUDE_WORK), chunk -> { });

    // Assert
    assertThat(closedDuringTurn).hasValue(0);
    assertThat(old.closeCount()).isEqualTo(1);
    assertThat(old.chatModel().requests()).hasSize(1);
    assertThat(claudeFactory.created()).last()
        .satisfies(created -> assertThat(created.adapters().chatModel().requests()).hasSize(1));
  }

  @Test
  void reload_RemovedStoredProvider_BringsBackTheEnvironmentOneWithItsKey() {
    // Arrange
    stored.save(new ProviderSettings(ProviderId.ANTHROPIC, "anthropic", "My Claude", null, null,
        List.of(), Map.of(), null, Map.of()));
    secrets.put(ProviderId.ANTHROPIC, Secret.of(WORK_KEY));
    LlmProviderRegistry registry = registry(ollamaFactory, claudeFactory);
    FakeLlmProviderAdapters storedOne = created(ProviderId.ANTHROPIC, registry);
    stored.delete(ProviderId.ANTHROPIC);
    secrets.delete(ProviderId.ANTHROPIC);

    // Act
    registry.reload(ProviderId.ANTHROPIC);

    // Assert
    assertThat(storedOne.closeCount()).isEqualTo(1);
    assertThat(claudeFactory.created()).last().satisfies(created -> {
      assertThat(created.definition().source()).isEqualTo(ProviderSource.ENVIRONMENT);
      assertThat(created.apiKey()).isEqualTo(ENV_KEY);
    });
  }

  @Test
  void reload_RemovedProviderWithoutEnvironmentOne_DropsIt() {
    // Arrange
    storeClaudeWork("Claude at work", WORK_KEY);
    LlmProviderRegistry registry = registry(ollamaFactory, claudeFactory);
    FakeLlmProviderAdapters old = created(CLAUDE_WORK, registry);
    stored.delete(CLAUDE_WORK);

    // Act
    registry.reload(CLAUDE_WORK);

    // Assert
    assertThat(old.closeCount()).isEqualTo(1);
    assertThatThrownBy(() -> registry.withAvailable(CLAUDE_WORK, LlmProviderAdapters::listModels))
        .isInstanceOfSatisfying(ProviderUnavailableException.class,
            error -> assertThat(error.getKind()).isNull());
  }

  @Test
  void withAvailable_ProviderWithoutKey_ThrowsUnavailableOfItsKind() {
    // Arrange
    stored.save(new ProviderSettings(CLAUDE_WORK, "anthropic", null, null, null, List.of(),
        Map.of(), null, Map.of()));
    LlmProviderRegistry registry = registry(ollamaFactory, claudeFactory);

    // Act & Assert
    assertThatThrownBy(() -> registry.withAvailable(CLAUDE_WORK, LlmProviderAdapters::listModels))
        .isInstanceOfSatisfying(ProviderUnavailableException.class,
            error -> assertThat(error.getKind()).isEqualTo(ProviderKind.ANTHROPIC));
  }

  @Test
  void all_ProviderOfAKindWithoutModule_IsLeftOut() {
    // Arrange
    storeClaudeWork("Claude at work", WORK_KEY);
    LlmProviderRegistry registry = registry(ollamaFactory);

    // Act
    List<ProviderId> providers =
        registry.all().stream().map(LlmProviderAdapters::provider).toList();

    // Assert
    assertThat(providers).containsExactly(ProviderId.OLLAMA);
  }

  @Test
  void all_ProviderThatCannotBeCreated_IsLeftOutAndTheOthersStay() {
    // Arrange
    claudeFactory.failWith(new IllegalStateException("broken client"));
    LlmProviderRegistry registry = registry(ollamaFactory, claudeFactory);

    // Act
    List<ProviderId> providers =
        registry.all().stream().map(LlmProviderAdapters::provider).toList();

    // Assert
    assertThat(providers).containsExactly(ProviderId.OLLAMA);
  }

  @Test
  void factories_TwoModulesOfOneKind_FailAtOnce() {
    // Arrange
    FakeLlmProviderFactory secondOllama = new FakeLlmProviderFactory(ProviderKind.OLLAMA);
    List<FakeLlmProviderFactory> factories = List.of(ollamaFactory, secondOllama);

    // Act & Assert
    assertThatThrownBy(() -> new LlmProviderFactories(List.copyOf(factories)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("OLLAMA");
  }

  private void storeClaudeWork(String displayName, String key) {
    stored.save(new ProviderSettings(CLAUDE_WORK, "anthropic", displayName, null, null,
        List.of(), Map.of(), null, Map.of()));
    secrets.put(CLAUDE_WORK, Secret.of(key));
  }

  private LlmProviderRegistry registry(FakeLlmProviderFactory... factories) {
    LlmProviderFactories catalog = new LlmProviderFactories(List.of(factories));
    ProviderConfigurations configurations = new ProviderConfigurations(stored,
        new ModuleEnvironmentProvidersAdapter(catalog),
        secrets, new FakeProviderPresetPort(FakeProviderPresetPort.CLAUDE),
        Mappers.getMapper(ProviderConfigurationMapper.class));
    return new LlmProviderRegistry(new ConfiguredProviderInstanceLoader(configurations, catalog));
  }

  private static FakeLlmProviderAdapters created(
      ProviderId provider, LlmProviderRegistry registry) {
    return registry.all().stream()
        .filter(adapters -> adapters.provider().equals(provider))
        .map(FakeLlmProviderAdapters.class::cast)
        .findFirst()
        .orElseThrow();
  }

  private static ChatRequest request(ProviderId provider) {
    return new ChatRequest(provider, "claude-opus-5-5", List.of(new ChatMessage(Role.USER, "hi")),
        false);
  }
}
