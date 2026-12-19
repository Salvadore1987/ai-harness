package dev.localllm.harness.application.service;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.StopModelCommand;
import dev.localllm.harness.application.dto.command.SwitchModelCommand;
import dev.localllm.harness.application.dto.command.ToggleThinkingCommand;
import dev.localllm.harness.application.dto.query.ListModelsCriteria;
import dev.localllm.harness.application.dto.query.ListRunningModelsCriteria;
import dev.localllm.harness.application.dto.result.ModelSummaryResult;
import dev.localllm.harness.application.dto.result.RunningModelResult;
import dev.localllm.harness.application.dto.result.StoppedModelResult;
import dev.localllm.harness.application.dto.result.ThinkingToggleResult;
import dev.localllm.harness.application.exception.ModelNotFoundException;
import dev.localllm.harness.application.exception.ModelNotRunningException;
import dev.localllm.harness.application.exception.ThinkingNotSupportedException;
import dev.localllm.harness.application.fixture.FakeModelCatalogPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.FakeRunningModelsPort;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.RunningModelInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModelServicesTest {

  private static final ProviderId OLLAMA = ProviderId.OLLAMA;

  private final TurnApplicationMapper mapper = Mappers.getMapper(TurnApplicationMapper.class);
  private final FakeProviderCatalogPort providers = new FakeProviderCatalogPort(
      FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.ANTHROPIC);
  private final FakeModelCatalogPort catalog = new FakeModelCatalogPort(
      FakeModelCatalogPort.QWEN, FakeModelCatalogPort.CODELLAMA);

  @Test
  void switchModel_WhenInstalled_ReturnsSummaryWithCapabilities() {
    // Arrange
    SwitchModelService service = new SwitchModelService(catalog, providers, mapper);

    // Act
    ModelSummaryResult result = service.execute(new SwitchModelCommand(OLLAMA, "qwen3.5:27b"));

    // Assert
    assertThat(result).isEqualTo(
        new ModelSummaryResult("qwen3.5:27b", "27B", "Q4_K_M", true, true, null));
  }

  @Test
  void switchModel_WhenMissing_ThrowsModelNotFound() {
    // Arrange
    SwitchModelService service = new SwitchModelService(catalog, providers, mapper);

    // Act & Assert
    assertThatThrownBy(() -> service.execute(new SwitchModelCommand(OLLAMA, "llama9:1t")))
        .isInstanceOfSatisfying(ModelNotFoundException.class, error -> {
          assertThat(error.getModel()).isEqualTo("llama9:1t");
          assertThat(error.getKind()).isEqualTo(ProviderKind.OLLAMA);
        });
  }

  @Test
  void toggleThinking_EnableOnThinkingModel_ReturnsEnabled() {
    // Arrange
    ToggleThinkingService service = new ToggleThinkingService(catalog, providers, mapper);

    // Act
    ThinkingToggleResult result =
        service.execute(new ToggleThinkingCommand(OLLAMA, "qwen3.5:27b", true));

    // Assert
    assertThat(result.enabled()).isTrue();
  }

  @Test
  void toggleThinking_EnableOnModelWithoutThinking_ThrowsNotSupported() {
    // Arrange
    ToggleThinkingService service = new ToggleThinkingService(catalog, providers, mapper);
    ToggleThinkingCommand command =
        new ToggleThinkingCommand(OLLAMA, "codellama:7b-instruct", true);

    // Act & Assert
    assertThatThrownBy(() -> service.execute(command))
        .isInstanceOf(ThinkingNotSupportedException.class);
  }

  @Test
  void toggleThinking_EnableOnUnknownModel_ThrowsModelNotFound() {
    // Arrange
    ToggleThinkingService service = new ToggleThinkingService(catalog, providers, mapper);

    // Act & Assert
    assertThatThrownBy(() -> service.execute(new ToggleThinkingCommand(OLLAMA, "missing", true)))
        .isInstanceOf(ModelNotFoundException.class);
  }

  @Test
  void toggleThinking_Disable_ReturnsDisabledForAnyModel() {
    // Arrange
    ToggleThinkingService service = new ToggleThinkingService(catalog, providers, mapper);

    // Act
    ThinkingToggleResult result =
        service.execute(new ToggleThinkingCommand(OLLAMA, "missing", false));

    // Assert
    assertThat(result.enabled()).isFalse();
  }

  @Test
  void listModels_WithPrefix_ReturnsMatchingModelsSortedByName() {
    // Arrange
    ListModelsQueryService service = new ListModelsQueryService(
        new FakeModelCatalogPort(
            FakeModelCatalogPort.QWEN,
            FakeModelCatalogPort.CODELLAMA,
            new ModelInfo("qwen2.5-coder:7b", "7B", "Q4_K_M", Set.of())),
        new FakeRunningModelsPort(), mapper);

    // Act
    List<ModelSummaryResult> result = service.execute(new ListModelsCriteria(OLLAMA, "qwen"));

    // Assert
    assertThat(result).extracting(ModelSummaryResult::name)
        .containsExactly("qwen2.5-coder:7b", "qwen3.5:27b");
  }

  @Test
  void listModels_ForProviderWithoutModels_ReturnsEmpty() {
    // Arrange
    ListModelsQueryService service = new ListModelsQueryService(catalog,
        new FakeRunningModelsPort().failWith(new IllegalStateException("not asked")), mapper);

    // Act
    List<ModelSummaryResult> result =
        service.execute(new ListModelsCriteria(ProviderId.ANTHROPIC, ""));

    // Assert
    assertThat(result).isEmpty();
  }

  @Test
  void switchModel_ToModelOfAnotherProvider_ThrowsModelNotFound() {
    // Arrange
    SwitchModelService service = new SwitchModelService(catalog, providers, mapper);
    SwitchModelCommand command = new SwitchModelCommand(ProviderId.ANTHROPIC, "qwen3.5:27b");

    // Act & Assert
    assertThatThrownBy(() -> service.execute(command))
        .isInstanceOf(ModelNotFoundException.class);
  }

  @Test
  void listRunningModels_WithPrefix_ReturnsMatchingLoadedModelsSortedByName() {
    // Arrange
    RunningModelInfo coder = new RunningModelInfo("qwen2.5-coder:7b", 5_000_000_000L, 0L, null,
        null, null);
    RunningModelInfo llama =
        new RunningModelInfo("llama3:8b", 6_000_000_000L, 0L, 8192, null, null);
    ListRunningModelsQueryService service = new ListRunningModelsQueryService(
        new FakeRunningModelsPort(FakeRunningModelsPort.QWEN, llama, coder), mapper);

    // Act
    List<RunningModelResult> result = service.execute(new ListRunningModelsCriteria("qwen"));

    // Assert
    assertThat(result).containsExactly(
        new RunningModelResult("qwen2.5-coder:7b", 5_000_000_000L, 0L, null, null, null),
        new RunningModelResult("qwen3.5:27b", 19_744_124_896L, 19_744_124_896L, 32768,
            FakeRunningModelsPort.QWEN.expiresAt(), 63490L));
  }

  @Test
  void listRunningModels_WhenNothingLoaded_ReturnsEmptyList() {
    // Arrange
    ListRunningModelsQueryService service =
        new ListRunningModelsQueryService(new FakeRunningModelsPort(), mapper);

    // Act
    List<RunningModelResult> result = service.execute(new ListRunningModelsCriteria(""));

    // Assert
    assertThat(result).isEmpty();
  }

  @Test
  void listModels_WhenModelIsLoaded_ReturnsItsPid() {
    // Arrange
    ListModelsQueryService service = new ListModelsQueryService(
        catalog, new FakeRunningModelsPort(FakeRunningModelsPort.QWEN), mapper);

    // Act
    List<ModelSummaryResult> result = service.execute(new ListModelsCriteria(OLLAMA, ""));

    // Assert
    assertThat(result).extracting(ModelSummaryResult::pid).containsExactly(null, 63490L);
  }

  @ParameterizedTest
  @ValueSource(strings = {"bge-m3:latest", "bge-m3", "65306"})
  void stopModel_ByNameOrPid_UnloadsOnlyThatModel(String target) {
    // Arrange
    RunningModelInfo embedding =
        new RunningModelInfo("bge-m3:latest", 689_187_061L, 0L, 8192, null, 65306L);
    FakeRunningModelsPort running =
        new FakeRunningModelsPort(FakeRunningModelsPort.QWEN, embedding);
    StopModelService service = new StopModelService(running, mapper);

    // Act
    StoppedModelResult result = service.execute(new StopModelCommand(target));

    // Assert
    assertThat(result).isEqualTo(new StoppedModelResult("bge-m3:latest", 65306L));
    assertThat(running.listRunning()).containsExactly(FakeRunningModelsPort.QWEN);
  }

  @ParameterizedTest
  @ValueSource(strings = {"codellama:7b-instruct", "qwen3.5", "6349", "1"})
  void stopModel_WhenNothingMatches_ThrowsNotRunningAndUnloadsNothing(String target) {
    // Arrange
    FakeRunningModelsPort running = new FakeRunningModelsPort(FakeRunningModelsPort.QWEN);
    StopModelService service = new StopModelService(running, mapper);

    // Act & Assert
    assertThatThrownBy(() -> service.execute(new StopModelCommand(target)))
        .isInstanceOf(ModelNotRunningException.class)
        .hasMessageContaining(target);
    assertThat(running.listRunning()).hasSize(1);
  }
}
