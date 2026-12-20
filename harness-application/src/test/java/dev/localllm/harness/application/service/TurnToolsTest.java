package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import dev.localllm.harness.application.fixture.FakeToolExecutorPort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.port.out.TurnOutputPort;

import static org.assertj.core.api.Assertions.assertThat;

class TurnToolsTest {

  @ParameterizedTest
  @EnumSource(PromptMode.class)
  void select_ClientOpensChats_OffersChatCreate(PromptMode mode) {
    // Arrange
    TurnTools tools = tools(new RecordingTurnOutputPort().openingChats());

    // Act
    List<ToolSpec> selected = tools.select(mode, Path.of("/work"), false, false, true);

    // Assert
    assertThat(selected).extracting(ToolSpec::name).contains(TurnOutputPort.CREATE_CHAT_TOOL);
  }

  @ParameterizedTest
  @EnumSource(PromptMode.class)
  void select_Terminal_HidesChatCreate(PromptMode mode) {
    // Arrange
    TurnTools tools = tools(new RecordingTurnOutputPort());

    // Act
    List<ToolSpec> selected = tools.select(mode, Path.of("/work"), false, false, true);

    // Assert
    assertThat(selected).extracting(ToolSpec::name)
        .doesNotContain(TurnOutputPort.CREATE_CHAT_TOOL);
  }

  private static TurnTools tools(TurnOutputPort output) {
    return new TurnTools(new FakeToolExecutorPort(TurnOutputPort.CREATE_CHAT_TOOL),
        new InMemorySkillCatalogPort().catalog(),
        new InMemoryKnowledgeCatalogPort().catalog(), output);
  }
}
