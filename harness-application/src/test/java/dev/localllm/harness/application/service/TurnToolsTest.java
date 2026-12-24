package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import dev.localllm.harness.application.fixture.FakeToolExecutorPort;
import dev.localllm.harness.application.fixture.InMemoryAgentCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.fixture.WorkflowFixtures;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.port.out.ApprovalPort;
import dev.localllm.harness.application.port.out.TurnOutputPort;

import static org.assertj.core.api.Assertions.assertThat;

class TurnToolsTest {

  @ParameterizedTest
  @EnumSource(PromptMode.class)
  void select_ClientOpensChats_OffersChatCreate(PromptMode mode) {
    // Arrange
    TurnTools tools = tools(new RecordingTurnOutputPort().openingChats());

    // Act
    List<ToolSpec> selected = tools.select(mode, Path.of("/work"), false, false, true, false);

    // Assert
    assertThat(selected).extracting(ToolSpec::name).contains(TurnOutputPort.CREATE_CHAT_TOOL);
  }

  @ParameterizedTest
  @EnumSource(PromptMode.class)
  void select_Terminal_HidesChatCreate(PromptMode mode) {
    // Arrange
    TurnTools tools = tools(new RecordingTurnOutputPort());

    // Act
    List<ToolSpec> selected = tools.select(mode, Path.of("/work"), false, false, true, false);

    // Assert
    assertThat(selected).extracting(ToolSpec::name)
        .doesNotContain(TurnOutputPort.CREATE_CHAT_TOOL);
  }

  @Test
  void select_PresentPlan_IsOfferedInPlanModeOnly() {
    // Arrange
    TurnTools tools = new TurnTools(new FakeToolExecutorPort(ApprovalPort.PRESENT_PLAN_TOOL),
        new InMemorySkillCatalogPort().catalog(),
        new InMemoryKnowledgeCatalogPort().catalog(), new RecordingTurnOutputPort(),
            new InMemoryAgentCatalogPort().tool());

    // Act
    List<ToolSpec> planning =
        tools.select(PromptMode.AGENT, Path.of("/work"), false, false, true, true);
    List<ToolSpec> working =
        tools.select(PromptMode.AGENT, Path.of("/work"), false, false, true, false);

    // Assert
    assertThat(TurnTools.hasPlanTool(planning)).isTrue();
    assertThat(working).isEmpty();
  }

  @ParameterizedTest
  @EnumSource(PromptMode.class)
  void select_UsableAgent_OffersAgentRunWithItsDescription(PromptMode mode) {
    // Arrange
    InMemoryAgentCatalogPort agents = new InMemoryAgentCatalogPort();
    agents.addBroken("broken", "not YAML");
    TurnTools tools = new TurnTools(new FakeToolExecutorPort(),
        new InMemorySkillCatalogPort().catalog(), new InMemoryKnowledgeCatalogPort().catalog(),
        new RecordingTurnOutputPort(), agents.tool());
    Path work = Path.of("/work");

    // Act
    List<ToolSpec> without = tools.select(mode, work, false, false, true, false);
    agents.save(WorkflowFixtures.agentDefinition("reviewer", null), null, null);
    List<ToolSpec> with = tools.select(mode, work, false, false, true, false);
    List<ToolSpec> unsupported = tools.select(mode, work, false, false, false, false);

    // Assert
    assertThat(without).isEmpty();
    assertThat(unsupported).isEmpty();
    assertThat(with).singleElement().satisfies(tool -> {
      assertThat(tool.name()).isEqualTo("agent_run");
      assertThat(tool.description()).endsWith("Agents:\n- reviewer: When to use");
      assertThat(tool.inputSchema()).contains("\"enum\":[\"reviewer\"]");
    });
  }

  private static TurnTools tools(TurnOutputPort output) {
    return new TurnTools(new FakeToolExecutorPort(TurnOutputPort.CREATE_CHAT_TOOL),
        new InMemorySkillCatalogPort().catalog(),
        new InMemoryKnowledgeCatalogPort().catalog(), output,
            new InMemoryAgentCatalogPort().tool());
  }

  @Test
  void select_AgentCreate_IsOfferedInEveryTurnOfTheChatAndNotToAgents() {
    // Arrange
    FakeToolExecutorPort registry = new FakeToolExecutorPort("agent_create", "write_file");
    TurnTools tools = new TurnTools(registry, new InMemorySkillCatalogPort().catalog(),
        new InMemoryKnowledgeCatalogPort().catalog(), new RecordingTurnOutputPort(),
        new InMemoryAgentCatalogPort().tool());
    Path work = Path.of("/work");

    // Act
    List<ToolSpec> chat = tools.select(PromptMode.CHAT, work, false, false, true, false);
    List<ToolSpec> agent = tools.select(PromptMode.AGENT, work, false, false, true, false);
    List<ToolSpec> engineChat = tools.selectForEngineChat(work, true);
    List<ToolSpec> unsupported = tools.selectForEngineChat(work, false);

    // Assert
    assertThat(chat).extracting(ToolSpec::name).containsExactly("agent_create");
    assertThat(agent).extracting(ToolSpec::name).containsExactly("agent_create", "write_file");
    assertThat(engineChat).extracting(ToolSpec::name).containsExactly("agent_create");
    assertThat(unsupported).isEmpty();
    assertThat(NodeTools.forAgent(registry.available())).extracting(ToolSpec::name)
        .containsExactly("write_file");
  }
}
