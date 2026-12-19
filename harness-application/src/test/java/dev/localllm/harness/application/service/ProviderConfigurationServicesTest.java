package dev.localllm.harness.application.service;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.DeleteProviderCommand;
import dev.localllm.harness.application.dto.command.ProviderDraft;
import dev.localllm.harness.application.dto.command.SaveProviderCommand;
import dev.localllm.harness.application.dto.command.SaveProviderCommand.Mode;
import dev.localllm.harness.application.dto.command.TestProviderCommand;
import dev.localllm.harness.application.dto.query.ListProviderDefinitionsCriteria;
import dev.localllm.harness.application.dto.query.ListProviderPresetsCriteria;
import dev.localllm.harness.application.dto.result.DeletedProviderResult;
import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.dto.result.ProviderModelResult;
import dev.localllm.harness.application.dto.result.ProviderOptionChoiceResult;
import dev.localllm.harness.application.dto.result.ProviderOptionResult;
import dev.localllm.harness.application.dto.result.ProviderOverridesResult;
import dev.localllm.harness.application.dto.result.ProviderPresetResult;
import dev.localllm.harness.application.dto.result.ProviderTestResult;
import dev.localllm.harness.application.exception.ActiveProviderDeletionException;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException.Problem;
import dev.localllm.harness.application.exception.ProviderAlreadyExistsException;
import dev.localllm.harness.application.exception.ProviderConnectionException;
import dev.localllm.harness.application.exception.ProviderConnectionException.Reason;
import dev.localllm.harness.application.exception.ProviderNotFoundException;
import dev.localllm.harness.application.exception.ReadOnlyProviderException;
import dev.localllm.harness.application.fixture.FakeEnvironmentProvidersPort;
import dev.localllm.harness.application.fixture.FakeProviderConnectionPort;
import dev.localllm.harness.application.fixture.FakeProviderPresetPort;
import dev.localllm.harness.application.fixture.InMemoryProviderDefinitionPort;
import dev.localllm.harness.application.fixture.InMemorySecretStorePort;
import dev.localllm.harness.application.fixture.RecordingProviderRegistryPort;
import dev.localllm.harness.application.mapper.ProviderConfigurationMapper;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.ProviderPreset;
import dev.localllm.harness.application.model.ProviderSettings;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.application.model.ProviderTestOutcome;
import dev.localllm.harness.application.model.Secret;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProviderConfigurationServicesTest {

  private static final ProviderId CLAUDE_WORK = new ProviderId("claude-work");
  private static final ProviderId GPU_BOX = new ProviderId("gpu-box");
  private static final ProviderId CLAUDE_CODE = new ProviderId("claude-code");
  private static final URI GPU_URL = URI.create("http://gpu-box.lan:11434");
  private static final String WORK_KEY = "sk-ant-work-1234wxyz";
  private static final String ENV_KEY = "sk-ant-env-5678envk";

  private final InMemoryProviderDefinitionPort stored = new InMemoryProviderDefinitionPort();
  private final InMemorySecretStorePort secrets = new InMemorySecretStorePort();
  private final FakeEnvironmentProvidersPort environment = new FakeEnvironmentProvidersPort(
      FakeEnvironmentProvidersPort.OLLAMA, FakeEnvironmentProvidersPort.ANTHROPIC)
      .withSecret(ProviderId.ANTHROPIC, Secret.of(ENV_KEY));
  private final FakeProviderPresetPort presets = new FakeProviderPresetPort(
      FakeProviderPresetPort.CLAUDE, FakeProviderPresetPort.REMOTE_OLLAMA,
      FakeProviderPresetPort.CLAUDE_CODE);
  private final FakeProviderConnectionPort connection = new FakeProviderConnectionPort();
  private final RecordingProviderRegistryPort registry = new RecordingProviderRegistryPort();
  private final ProviderConfigurationMapper mapper =
      Mappers.getMapper(ProviderConfigurationMapper.class);
  private final ProviderConfigurations configurations =
      new ProviderConfigurations(stored, environment, secrets, presets, mapper);
  private final SaveProviderService save =
      new SaveProviderService(configurations, stored, secrets, registry);
  private final DeleteProviderService delete =
      new DeleteProviderService(configurations, stored, secrets, registry, mapper);
  private final TestProviderService test =
      new TestProviderService(configurations, connection, mapper);
  private final ListProviderDefinitionsQueryService list =
      new ListProviderDefinitionsQueryService(configurations);
  private final ListProviderPresetsQueryService listPresets =
      new ListProviderPresetsQueryService(presets, mapper);

  @Test
  void save_NewFromPresetWithKeyOnly_TakesPresetValuesAndStoresKey() {
    // Arrange
    SaveProviderCommand command = new SaveProviderCommand(Mode.CREATE, claudeDraft(WORK_KEY));

    // Act
    ProviderDefinitionResult result = save.execute(command);

    // Assert
    assertThat(result).isEqualTo(new ProviderDefinitionResult(CLAUDE_WORK, "Claude API",
        ProviderKind.ANTHROPIC, "anthropic", URI.create("https://api.anthropic.com"),
        "claude-opus-5-5", List.of(new ProviderModelResult("claude-opus-5-5", 1_000_000, true)),
        Map.of(), null, Map.of(), ProviderSource.STORED, true, "wxyz",
        new ProviderOverridesResult(null, null, null, List.of(), Map.of())));
    assertThat(secrets.find(CLAUDE_WORK)).hasValueSatisfying(
        secret -> assertThat(secret.reveal()).isEqualTo(WORK_KEY));
    assertThat(stored.find(CLAUDE_WORK)).hasValue(new ProviderSettings(CLAUDE_WORK, "anthropic",
        null, null, null, List.of(), Map.of(), null, Map.of()));
    assertThat(registry.reloaded()).containsExactly(CLAUDE_WORK);
  }

  @Test
  void save_NewWithOwnValues_KeepsThemTrimmedAndHeadersInOrder() {
    // Arrange
    Map<String, String> headers = new LinkedHashMap<>();
    headers.put("X-Team", "ml");
    headers.put("Accept-Language", "ru");
    ProviderDraft draft = new ProviderDraft(GPU_BOX, "ollama-remote", "  GPU box ", GPU_URL,
        " qwen3.5:122b ", List.of(new ProviderModel("qwen3.5:122b", 262_144, true)), headers,
        32_768, null, null);

    // Act
    ProviderDefinitionResult result = save.execute(new SaveProviderCommand(Mode.CREATE, draft));

    // Assert
    assertThat(result.displayName()).isEqualTo("GPU box");
    assertThat(result.defaultModel()).isEqualTo("qwen3.5:122b");
    assertThat(result.baseUrl()).isEqualTo(GPU_URL);
    assertThat(result.models())
        .containsExactly(new ProviderModelResult("qwen3.5:122b", 262_144, true));
    assertThat(result.headers().keySet()).containsExactly("X-Team", "Accept-Language");
    assertThat(result.fallbackContextLength()).isEqualTo(32_768);
    assertThat(result.hasKey()).isFalse();
    assertThat(result.keyHint()).isEmpty();
    assertThat(result.overrides()).isEqualTo(new ProviderOverridesResult("GPU box", GPU_URL,
        "qwen3.5:122b", List.of(new ProviderModelResult("qwen3.5:122b", 262_144, true)), Map.of()));
  }

  @Test
  void save_ValuesEqualToThePreset_KeepsThemFollowingThePreset() {
    // Arrange
    ProviderDraft draft = new ProviderDraft(CLAUDE_WORK, "anthropic", "Claude API",
        URI.create("https://api.anthropic.com"), "claude-opus-5-5",
        List.of(new ProviderModel("claude-opus-5-5", 1_000_000, true)), Map.of(), null,
        null, Secret.of(WORK_KEY));

    // Act
    save.execute(new SaveProviderCommand(Mode.CREATE, draft));

    // Assert
    assertThat(stored.find(CLAUDE_WORK)).hasValue(new ProviderSettings(CLAUDE_WORK, "anthropic",
        null, null, null, List.of(), Map.of(), null, Map.of()));
  }

  @Test
  void save_OwnWindowOfAPresetModel_ReplacesThePresetWindow() {
    // Arrange
    ProviderDraft draft = new ProviderDraft(CLAUDE_WORK, "anthropic", null, null, null,
        List.of(new ProviderModel("claude-opus-5-5", 200_000, true),
            new ProviderModel("claude-haiku-5-5", 200_000, false)),
        Map.of(), null, null, Secret.of(WORK_KEY));

    // Act
    ProviderDefinitionResult result = save.execute(new SaveProviderCommand(Mode.CREATE, draft));

    // Assert
    assertThat(result.models()).containsExactly(
        new ProviderModelResult("claude-opus-5-5", 200_000, true),
        new ProviderModelResult("claude-haiku-5-5", 200_000, false));
  }

  @Test
  void list_PresetChangedAfterTheProviderWasAdded_ProviderFollowsThePreset() {
    // Arrange
    save.execute(new SaveProviderCommand(Mode.CREATE, claudeDraft(WORK_KEY)));
    ProviderPreset newer = new ProviderPreset("anthropic", "Claude API", ProviderKind.ANTHROPIC,
        URI.create("https://api.anthropic.com"), "claude-opus-6", true, null, false, List.of(),
        List.of());
    ListProviderDefinitionsQueryService newerList = new ListProviderDefinitionsQueryService(
        new ProviderConfigurations(stored, environment, secrets,
            new FakeProviderPresetPort(newer), mapper));

    // Act
    List<ProviderDefinitionResult> result =
        newerList.execute(new ListProviderDefinitionsCriteria(ProviderKind.ANTHROPIC));

    // Assert
    assertThat(result).filteredOn(provider -> provider.provider().equals(CLAUDE_WORK))
        .singleElement()
        .extracting(ProviderDefinitionResult::defaultModel).isEqualTo("claude-opus-6");
  }

  @Test
  void list_StoredProviderOfAnUnknownPreset_IsLeftOut() {
    // Arrange
    stored.save(new ProviderSettings(GPU_BOX, "removed-preset", null, GPU_URL, "qwen",
        List.of(), Map.of(), null, Map.of()));

    // Act
    List<ProviderDefinitionResult> result =
        list.execute(new ListProviderDefinitionsCriteria(null));

    // Assert
    assertThat(result).extracting(ProviderDefinitionResult::provider)
        .containsExactly(ProviderId.OLLAMA, ProviderId.ANTHROPIC);
  }

  @Test
  void save_NewWithStoredId_ThrowsAlreadyExists() {
    // Arrange
    save.execute(new SaveProviderCommand(Mode.CREATE, claudeDraft(WORK_KEY)));
    SaveProviderCommand again = new SaveProviderCommand(Mode.CREATE, claudeDraft("sk-other-0000"));

    // Act & Assert
    assertThatThrownBy(() -> save.execute(again))
        .isInstanceOf(ProviderAlreadyExistsException.class)
        .extracting("code").isEqualTo(ProviderAlreadyExistsException.CODE);
    assertThat(secrets.find(CLAUDE_WORK)).hasValueSatisfying(
        secret -> assertThat(secret.reveal()).isEqualTo(WORK_KEY));
  }

  @Test
  void save_NewWithIdOfEnvironmentProvider_TakesItsPlace() {
    // Arrange
    ProviderDraft draft = new ProviderDraft(ProviderId.ANTHROPIC, "anthropic", "Claude (личный)",
        null, null, List.of(), Map.of(), null, null, Secret.of(WORK_KEY));

    // Act
    save.execute(new SaveProviderCommand(Mode.CREATE, draft));

    // Assert
    assertThat(list.execute(new ListProviderDefinitionsCriteria(ProviderKind.ANTHROPIC)))
        .singleElement()
        .satisfies(result -> {
          assertThat(result.displayName()).isEqualTo("Claude (личный)");
          assertThat(result.source()).isEqualTo(ProviderSource.STORED);
          assertThat(result.keyHint()).isEqualTo("wxyz");
        });
  }

  @Test
  void save_NewWithoutRequiredKey_ThrowsAndStoresNothing() {
    // Arrange
    SaveProviderCommand command = new SaveProviderCommand(Mode.CREATE, claudeDraft(null));

    // Act & Assert
    assertProblem(() -> save.execute(command), Problem.KEY_REQUIRED);
    assertThat(stored.findAll()).isEmpty();
    assertThat(registry.reloaded()).isEmpty();
  }

  @Test
  void save_UnknownPreset_ThrowsUnknownPreset() {
    // Arrange
    ProviderDraft draft = new ProviderDraft(GPU_BOX, "lm-studio", null, GPU_URL, "qwen",
        List.of(), Map.of(), null, null, null);

    // Act & Assert
    assertProblem(() -> save.execute(new SaveProviderCommand(Mode.CREATE, draft)),
        Problem.UNKNOWN_PRESET);
  }

  @Test
  void save_PresetWithoutAddressAndNoneEntered_ThrowsBaseUrl() {
    // Arrange
    ProviderDraft draft = new ProviderDraft(GPU_BOX, "ollama-remote", null, null, "qwen",
        List.of(), Map.of(), null, null, null);

    // Act & Assert
    assertProblem(() -> save.execute(new SaveProviderCommand(Mode.CREATE, draft)),
        Problem.BASE_URL);
  }

  @Test
  void save_PresetWithoutModelAndNoneEntered_ThrowsDefaultModel() {
    // Arrange
    ProviderDraft draft = new ProviderDraft(GPU_BOX, "ollama-remote", null, GPU_URL, null,
        List.of(), Map.of(), null, null, null);

    // Act & Assert
    assertProblem(() -> save.execute(new SaveProviderCommand(Mode.CREATE, draft)),
        Problem.DEFAULT_MODEL);
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("invalidDrafts")
  void save_InvalidField_ThrowsItsProblem(String field, ProviderDraft draft, Problem problem) {
    // Act & Assert
    assertProblem(() -> save.execute(new SaveProviderCommand(Mode.CREATE, draft)), problem);
    assertThat(stored.findAll()).isEmpty();
  }

  static Stream<Arguments> invalidDrafts() {
    return Stream.of(
        Arguments.of("blank name", gpuDraft("  ", GPU_URL, "qwen", List.of(), Map.of(), null),
            Problem.DISPLAY_NAME),
        Arguments.of("long name", gpuDraft("x".repeat(65), GPU_URL, "qwen", List.of(),
            Map.of(), null), Problem.DISPLAY_NAME),
        Arguments.of("ftp address", gpuDraft(null, URI.create("ftp://gpu-box.lan"), "qwen",
            List.of(), Map.of(), null), Problem.BASE_URL),
        Arguments.of("relative address", gpuDraft(null, URI.create("/v1"), "qwen", List.of(),
            Map.of(), null), Problem.BASE_URL),
        Arguments.of("blank model", gpuDraft(null, GPU_URL, " ", List.of(), Map.of(), null),
            Problem.DEFAULT_MODEL),
        Arguments.of("model twice", gpuDraft(null, GPU_URL, "qwen",
            List.of(new ProviderModel("qwen", null, false), new ProviderModel("qwen", 8192, false)),
            Map.of(), null), Problem.MODELS),
        Arguments.of("model without name", gpuDraft(null, GPU_URL, "qwen",
            List.of(new ProviderModel(" ", null, false)), Map.of(), null), Problem.MODELS),
        Arguments.of("zero window", gpuDraft(null, GPU_URL, "qwen",
            List.of(new ProviderModel("qwen", 0, false)), Map.of(), null), Problem.MODELS),
        Arguments.of("header name", gpuDraft(null, GPU_URL, "qwen", List.of(),
            Map.of("X Team", "ml"), null), Problem.HEADERS),
        Arguments.of("header line break", gpuDraft(null, GPU_URL, "qwen", List.of(),
            Map.of("X-Team", "ml\r\nX-Evil: 1"), null), Problem.HEADERS),
        Arguments.of("fallback window", gpuDraft(null, GPU_URL, "qwen", List.of(), Map.of(), -1),
            Problem.CONTEXT_LENGTH));
  }

  @Test
  void save_ChangeWithoutKey_KeepsStoredKey() {
    // Arrange
    save.execute(new SaveProviderCommand(Mode.CREATE, claudeDraft(WORK_KEY)));
    ProviderDraft change = new ProviderDraft(CLAUDE_WORK, "anthropic", "Claude (работа)", null,
        "claude-sonnet-5-5", List.of(), Map.of(), null, null, null);

    // Act
    ProviderDefinitionResult result = save.execute(new SaveProviderCommand(Mode.UPDATE, change));

    // Assert
    assertThat(result.displayName()).isEqualTo("Claude (работа)");
    assertThat(result.defaultModel()).isEqualTo("claude-sonnet-5-5");
    assertThat(result.keyHint()).isEqualTo("wxyz");
    assertThat(secrets.find(CLAUDE_WORK)).hasValueSatisfying(
        secret -> assertThat(secret.reveal()).isEqualTo(WORK_KEY));
  }

  @Test
  void save_ChangeWithNewKey_ReplacesKey() {
    // Arrange
    save.execute(new SaveProviderCommand(Mode.CREATE, claudeDraft(WORK_KEY)));

    // Act
    ProviderDefinitionResult result = save.execute(
        new SaveProviderCommand(Mode.UPDATE, claudeDraft("sk-ant-new-0000newk")));

    // Assert
    assertThat(result.keyHint()).isEqualTo("newk");
  }

  @Test
  void save_ChangeOfUnknownProvider_ThrowsNotFound() {
    // Arrange
    SaveProviderCommand command = new SaveProviderCommand(Mode.UPDATE, claudeDraft(WORK_KEY));

    // Act & Assert
    assertThatThrownBy(() -> save.execute(command))
        .isInstanceOf(ProviderNotFoundException.class)
        .extracting("code").isEqualTo(ProviderNotFoundException.CODE);
  }

  @Test
  void save_ChangeOfEnvironmentProvider_ThrowsReadOnly() {
    // Arrange
    ProviderDraft draft = new ProviderDraft(ProviderId.ANTHROPIC, "anthropic", null, null, null,
        List.of(), Map.of(), null, null, Secret.of(WORK_KEY));

    // Act & Assert
    assertThatThrownBy(() -> save.execute(new SaveProviderCommand(Mode.UPDATE, draft)))
        .isInstanceOf(ReadOnlyProviderException.class)
        .extracting("code").isEqualTo(ReadOnlyProviderException.CODE);
    assertThat(secrets.find(ProviderId.ANTHROPIC)).isEmpty();
  }

  @Test
  void save_ChangeToAnotherPreset_ThrowsPresetChanged() {
    // Arrange
    save.execute(new SaveProviderCommand(Mode.CREATE,
        gpuDraft(null, GPU_URL, "qwen", List.of(), Map.of(), null)));
    ProviderDraft change = new ProviderDraft(GPU_BOX, "anthropic", null, null, null, List.of(),
        Map.of(), null, null, Secret.of(WORK_KEY));

    // Act & Assert
    assertProblem(() -> save.execute(new SaveProviderCommand(Mode.UPDATE, change)),
        Problem.PRESET_CHANGED);
  }

  @Test
  void delete_StoredProvider_RemovesItAndItsKey() {
    // Arrange
    save.execute(new SaveProviderCommand(Mode.CREATE, claudeDraft(WORK_KEY)));

    // Act
    DeletedProviderResult result =
        delete.execute(new DeleteProviderCommand(CLAUDE_WORK, ProviderId.OLLAMA));

    // Assert
    assertThat(result).isEqualTo(new DeletedProviderResult(CLAUDE_WORK, false));
    assertThat(stored.findAll()).isEmpty();
    assertThat(secrets.find(CLAUDE_WORK)).isEmpty();
    assertThat(registry.reloaded()).containsExactly(CLAUDE_WORK, CLAUDE_WORK);
  }

  @Test
  void delete_ProviderInUse_ThrowsAndKeepsIt() {
    // Arrange
    save.execute(new SaveProviderCommand(Mode.CREATE, claudeDraft(WORK_KEY)));
    DeleteProviderCommand command = new DeleteProviderCommand(CLAUDE_WORK, CLAUDE_WORK);

    // Act & Assert
    assertThatThrownBy(() -> delete.execute(command))
        .isInstanceOf(ActiveProviderDeletionException.class)
        .extracting("code").isEqualTo(ActiveProviderDeletionException.CODE);
    assertThat(stored.find(CLAUDE_WORK)).isPresent();
    assertThat(secrets.find(CLAUDE_WORK)).isPresent();
    assertThat(registry.reloaded()).containsExactly(CLAUDE_WORK);
  }

  @Test
  void delete_EnvironmentProvider_ThrowsReadOnly() {
    // Arrange
    DeleteProviderCommand command =
        new DeleteProviderCommand(ProviderId.ANTHROPIC, ProviderId.OLLAMA);

    // Act & Assert
    assertThatThrownBy(() -> delete.execute(command))
        .isInstanceOf(ReadOnlyProviderException.class);
  }

  @Test
  void delete_UnknownProvider_ThrowsNotFound() {
    // Arrange
    DeleteProviderCommand command = new DeleteProviderCommand(GPU_BOX, ProviderId.OLLAMA);

    // Act & Assert
    assertThatThrownBy(() -> delete.execute(command))
        .isInstanceOf(ProviderNotFoundException.class);
  }

  @Test
  void delete_StoredProviderInPlaceOfEnvironmentOne_RestoresEnvironmentOne() {
    // Arrange
    save.execute(new SaveProviderCommand(Mode.CREATE, new ProviderDraft(ProviderId.ANTHROPIC,
        "anthropic", null, null, null, List.of(), Map.of(), null, null, Secret.of(WORK_KEY))));

    // Act
    DeletedProviderResult result =
        delete.execute(new DeleteProviderCommand(ProviderId.ANTHROPIC, ProviderId.OLLAMA));

    // Assert
    assertThat(result.environmentRestored()).isTrue();
    assertThat(list.execute(new ListProviderDefinitionsCriteria(ProviderKind.ANTHROPIC)))
        .singleElement()
        .satisfies(provider -> {
          assertThat(provider.source()).isEqualTo(ProviderSource.ENVIRONMENT);
          assertThat(provider.keyHint()).isEqualTo("envk");
        });
  }

  @Test
  void list_StoredAndEnvironment_OrdersByKindThenIdWithoutKeys() {
    // Arrange
    save.execute(new SaveProviderCommand(Mode.CREATE, claudeDraft(WORK_KEY)));
    save.execute(new SaveProviderCommand(Mode.CREATE,
        gpuDraft(null, GPU_URL, "qwen", List.of(), Map.of(), null)));

    // Act
    List<ProviderDefinitionResult> result =
        list.execute(new ListProviderDefinitionsCriteria(null));

    // Assert
    assertThat(result).extracting(ProviderDefinitionResult::provider)
        .containsExactly(GPU_BOX, ProviderId.OLLAMA, ProviderId.ANTHROPIC, CLAUDE_WORK);
    assertThat(result).extracting(ProviderDefinitionResult::keyHint)
        .containsExactly("", "", "envk", "wxyz");
    assertThat(result).extracting(ProviderDefinitionResult::hasKey)
        .containsExactly(false, false, true, true);
    assertThat(result.toString()).doesNotContain(WORK_KEY).doesNotContain(ENV_KEY);
  }

  @Test
  void listPresets_ByKind_ReturnsMatchingInCatalogOrder() {
    // Act
    List<ProviderPresetResult> all = listPresets.execute(new ListProviderPresetsCriteria(null));
    List<ProviderPresetResult> ollama =
        listPresets.execute(new ListProviderPresetsCriteria(ProviderKind.OLLAMA));

    // Assert
    assertThat(all).extracting(ProviderPresetResult::id)
        .containsExactly("anthropic", "ollama-remote", "claude-code");
    assertThat(all.getFirst().models())
        .containsExactly(new ProviderModelResult("claude-opus-5-5", 1_000_000, true));
    assertThat(all.getFirst().keysPage())
        .isEqualTo(URI.create("https://platform.claude.com/settings/keys"));
    assertThat(ollama).singleElement().satisfies(preset -> {
      assertThat(preset.keyRequired()).isFalse();
      assertThat(preset.baseUrl()).isNull();
    });
  }

  @Test
  void test_DraftWithKey_TriesItAndReturnsModelsAndReply() {
    // Arrange
    connection.answering(new ProviderTestOutcome(List.of("claude-opus-5-5", "claude-haiku-5-5"),
        "Привет!"));

    // Act
    ProviderTestResult result = test.execute(new TestProviderCommand(claudeDraft(WORK_KEY)));

    // Assert
    assertThat(result).isEqualTo(new ProviderTestResult(CLAUDE_WORK,
        List.of("claude-opus-5-5", "claude-haiku-5-5"), "Привет!"));
    assertThat(connection.attempts()).singleElement().satisfies(attempt -> {
      assertThat(attempt.definition().defaultModel()).isEqualTo("claude-opus-5-5");
      assertThat(attempt.secret()).isNotNull()
          .extracting(Secret::reveal).isEqualTo(WORK_KEY);
    });
    assertThat(stored.findAll()).isEmpty();
  }

  @Test
  void test_DraftWithoutKey_UsesConfiguredKeyOfTheSameHost() {
    // Arrange
    ProviderDraft draft = new ProviderDraft(ProviderId.ANTHROPIC, "anthropic", null, null,
        "claude-haiku-5-5", List.of(), Map.of(), null, null, null);

    // Act
    test.execute(new TestProviderCommand(draft));

    // Assert
    assertThat(connection.attempts()).singleElement()
        .extracting(FakeProviderConnectionPort.Attempt::secret).isNotNull()
        .extracting(Secret::reveal).isEqualTo(ENV_KEY);
  }

  @Test
  void test_DraftWithoutKeyForAnotherHost_NeverSendsConfiguredKey() {
    // Arrange
    ProviderDraft draft = new ProviderDraft(ProviderId.ANTHROPIC, "anthropic", null,
        URI.create("https://proxy.example.com"), null, List.of(), Map.of(), null, null, null);

    // Act & Assert
    assertProblem(() -> test.execute(new TestProviderCommand(draft)), Problem.KEY_REQUIRED);
    assertThat(connection.attempts()).isEmpty();
  }

  @Test
  void test_ProviderRejectsKey_PassesFailureOn() {
    // Arrange
    connection.failing(new ProviderConnectionException(CLAUDE_WORK,
        Reason.CREDENTIALS_REJECTED, "401 invalid x-api-key", null));
    TestProviderCommand command = new TestProviderCommand(claudeDraft(WORK_KEY));

    // Act & Assert
    assertThatThrownBy(() -> test.execute(command))
        .isInstanceOf(ProviderConnectionException.class)
        .hasMessageNotContaining(WORK_KEY)
        .extracting("reason").isEqualTo(Reason.CREDENTIALS_REJECTED);
  }

  @Test
  void test_InvalidDraft_DoesNotCallProvider() {
    // Arrange
    ProviderDraft draft = gpuDraft(null, URI.create("file:///etc/passwd"), "qwen", List.of(),
        Map.of(), null);

    // Act & Assert
    assertProblem(() -> test.execute(new TestProviderCommand(draft)), Problem.BASE_URL);
    assertThat(connection.attempts()).isEmpty();
  }

  @Test
  void save_OptionsOfTheKind_KeepsOwnValuesAndCompletesDefaults() {
    // Arrange
    Map<String, String> options = new LinkedHashMap<>();
    options.put("executable", "~/.local/bin/claude");
    options.put("auth", "subscription");
    options.put("maxTurns", "40");

    // Act
    ProviderDefinitionResult result = save.execute(
        new SaveProviderCommand(Mode.CREATE, claudeCodeDraft(options, null)));

    // Assert
    assertThat(result.options()).containsExactly(Map.entry("executable", "~/.local/bin/claude"),
        Map.entry("auth", "subscription"), Map.entry("maxTurns", "40"));
    assertThat(result.overrides()).isNotNull();
    assertThat(result.overrides().options()).containsOnlyKeys("executable", "maxTurns");
    assertThat(stored.find(CLAUDE_CODE)).hasValueSatisfying(settings -> assertThat(
        settings.options()).containsOnlyKeys("executable", "maxTurns"));
  }

  @Test
  void save_NoOptions_TakesTheDefaultsOfThePreset() {
    // Arrange
    SaveProviderCommand command = new SaveProviderCommand(Mode.CREATE,
        claudeCodeDraft(Map.of(), null));

    // Act
    ProviderDefinitionResult result = save.execute(command);

    // Assert
    assertThat(result.options()).containsExactly(Map.entry("auth", "subscription"));
  }

  static Stream<Arguments> invalidOptions() {
    return Stream.of(
        Arguments.of(Map.of("model", "opus")),
        Arguments.of(Map.of("auth", "oauth")),
        Arguments.of(Map.of("maxTurns", "0")),
        Arguments.of(Map.of("maxTurns", "ten")),
        Arguments.of(Map.of("executable", " ")),
        Arguments.of(Map.of("executable", "/bin/claude\nrm")));
  }

  @ParameterizedTest
  @MethodSource("invalidOptions")
  void save_OptionThePresetDoesNotTake_ThrowsOptionsAndStoresNothing(
      Map<String, String> options) {
    // Arrange
    SaveProviderCommand command = new SaveProviderCommand(Mode.CREATE,
        claudeCodeDraft(options, null));

    // Act & Assert
    assertProblem(() -> save.execute(command), Problem.OPTIONS);
    assertThat(stored.find(CLAUDE_CODE)).isEmpty();
  }

  @Test
  void save_ChoiceThatRequiresAKeyWithoutOne_ThrowsKeyRequired() {
    // Arrange
    SaveProviderCommand command = new SaveProviderCommand(Mode.CREATE,
        claudeCodeDraft(Map.of("auth", "api-key"), null));

    // Act & Assert
    assertProblem(() -> save.execute(command), Problem.KEY_REQUIRED);
    assertThat(stored.find(CLAUDE_CODE)).isEmpty();
  }

  @Test
  void save_ChoiceThatRequiresAKeyWithOne_StoresTheKey() {
    // Arrange
    SaveProviderCommand command = new SaveProviderCommand(Mode.CREATE,
        claudeCodeDraft(Map.of("auth", "api-key"), WORK_KEY));

    // Act
    ProviderDefinitionResult result = save.execute(command);

    // Assert
    assertThat(result.hasKey()).isTrue();
    assertThat(result.options()).containsEntry("auth", "api-key");
  }

  @Test
  void save_ChangeWithoutOptions_KeepsTheStoredOptions() {
    // Arrange
    save.execute(new SaveProviderCommand(Mode.CREATE,
        claudeCodeDraft(Map.of("maxTurns", "40"), null)));
    ProviderDraft change = new ProviderDraft(CLAUDE_CODE, "claude-code", "Claude Code (home)",
        null, null, List.of(), Map.of(), null, null, null);

    // Act
    ProviderDefinitionResult result = save.execute(new SaveProviderCommand(Mode.UPDATE, change));

    // Assert
    assertThat(result.displayName()).isEqualTo("Claude Code (home)");
    assertThat(result.options()).containsEntry("maxTurns", "40");
  }

  @Test
  void save_ChangeWithOptions_ReplacesTheStoredOptions() {
    // Arrange
    save.execute(new SaveProviderCommand(Mode.CREATE,
        claudeCodeDraft(Map.of("maxTurns", "40"), null)));

    // Act
    ProviderDefinitionResult result = save.execute(new SaveProviderCommand(Mode.UPDATE,
        claudeCodeDraft(Map.of("executable", "/opt/claude"), null)));

    // Assert
    assertThat(result.options()).containsExactly(Map.entry("executable", "/opt/claude"),
        Map.entry("auth", "subscription"));
  }

  @Test
  void listPresets_PresetWithOptions_DescribesThem() {
    // Arrange
    ListProviderPresetsCriteria criteria =
        new ListProviderPresetsCriteria(ProviderKind.CLAUDE_CODE);

    // Act
    List<ProviderPresetResult> result = listPresets.execute(criteria);

    // Assert
    assertThat(result).singleElement().satisfies(preset -> {
      assertThat(preset.options()).extracting(ProviderOptionResult::name)
          .containsExactly("executable", "auth", "maxTurns");
      assertThat(preset.options().get(1).choices()).containsExactly(
          new ProviderOptionChoiceResult("subscription", false),
          new ProviderOptionChoiceResult("api-key", true));
      assertThat(preset.options().get(1).defaultValue()).isEqualTo("subscription");
    });
  }

  private static ProviderDraft claudeDraft(@Nullable String key) {
    return new ProviderDraft(CLAUDE_WORK, "anthropic", null, null, null, List.of(), Map.of(),
        null, null, key == null ? null : Secret.of(key));
  }

  private static ProviderDraft gpuDraft(@Nullable String displayName, URI baseUrl,
      String defaultModel, List<ProviderModel> models, Map<String, String> headers,
      @Nullable Integer fallbackContextLength) {
    return new ProviderDraft(GPU_BOX, "ollama-remote", displayName, baseUrl, defaultModel,
        models, headers, fallbackContextLength, null, null);
  }

  private static ProviderDraft claudeCodeDraft(Map<String, String> options,
      @Nullable String key) {
    return new ProviderDraft(CLAUDE_CODE, "claude-code", null, null, null, List.of(), Map.of(),
        null, options, key == null ? null : Secret.of(key));
  }

  private static void assertProblem(
      ThrowingCallable call, Problem problem) {
    assertThatThrownBy(call)
        .isInstanceOf(InvalidProviderDefinitionException.class)
        .extracting("problem").isEqualTo(problem);
  }
}
