package dev.localllm.harness.application.fixture;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.mapper.WorkflowApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;
import dev.localllm.harness.application.port.out.AgentCatalogPort;
import dev.localllm.harness.application.port.out.ToolExecutorPort;
import dev.localllm.harness.application.service.AgentCatalog;
import dev.localllm.harness.application.service.AgentParallelLimit;
import dev.localllm.harness.application.service.AgentTurns;
import dev.localllm.harness.application.service.AgentValidator;
import dev.localllm.harness.application.service.NodeExecutor;
import dev.localllm.harness.application.service.RunSubAgentService;
import dev.localllm.harness.application.service.TurnCancellation;
import dev.localllm.harness.application.service.WorkflowValidator;

/**
 * Short ways to write workflows in tests.
 */
public final class WorkflowFixtures {

  private WorkflowFixtures() {
  }

  /**
   * An agent with a prompt that uses no names.
   *
   * @param outcomes targets by outcome
   * @param tools its tools
   * @return the node
   */
  public static WorkflowNode agent(Map<String, List<String>> outcomes, String... tools) {
    return new WorkflowNode(WorkflowNodeType.AGENT, "ollama", "qwen3.5:27b", false,
        List.of(tools), "Work", outcomes, null, null, null);
  }

  /**
   * A node whose work an agent of the catalog does.
   *
   * @param agent name of the agent
   * @param outcomes targets by outcome
   * @return the node
   */
  public static WorkflowNode agentNode(String agent, Map<String, List<String>> outcomes) {
    return new WorkflowNode(WorkflowNodeType.AGENT, agent, null, null, false, List.of(), "Work",
        outcomes, null, null, null);
  }

  /**
   * An agent on the local model, with the role {@code Role}.
   *
   * @param name its name
   * @param permissionMode its mode, {@code null} for that of the caller
   * @return the agent
   */
  public static AgentDefinition agentDefinition(String name,
      @Nullable PermissionMode permissionMode) {
    return new AgentDefinition(name, "When to use", "ollama", "qwen3.5:27b", false, List.of(),
        "Role", permissionMode, null, Map.of());
  }

  /**
   * Runs the nodes; their agents may call others down to the third level.
   *
   * @param agentTurns runs the turns
   * @param tools all registered tools
   * @param agents agents that may be called, on the local model
   * @return the executor
   */
  public static NodeExecutor nodeExecutor(AgentTurns agentTurns, ToolExecutorPort tools,
      InMemoryAgentCatalogPort agents) {
    FakeToolCallInspectorPort inspector = new FakeToolCallInspectorPort();
    AgentApplicationMapper agentMapper = Mappers.getMapper(AgentApplicationMapper.class);
    RunSubAgentService subAgents = new RunSubAgentService(agents.tool(), agentTurns,
        new FakeModelCatalogPort(FakeModelCatalogPort.QWEN), tools, inspector,
        new FakeApprovalPort(), new FakeAgentEnginePort(), new RecordingTurnOutputPort(),
        new TurnCancellation(), new InMemorySubAgentRecordPort(), agentMapper, 3);
    return new NodeExecutor(agentTurns, subAgents, new AgentParallelLimit(4), tools, inspector,
        Mappers.getMapper(WorkflowApplicationMapper.class), agentMapper);
  }

  /**
   * A validator that knows the provider {@code ollama} and no skills.
   *
   * @param agents agents the nodes may name
   * @return the validator
   */
  public static WorkflowValidator validator(AgentCatalogPort agents) {
    return new WorkflowValidator(new AgentCatalog(agents, new FakeProjectDirectoryPort()),
        new AgentValidator(new FakeProviderCatalogPort(FakeProviderCatalogPort.OLLAMA),
            new InMemorySkillCatalogPort().catalog()));
  }

  /**
   * An agent with the single outcome {@code done}.
   *
   * @param targets where it leads
   * @return the node
   */
  public static WorkflowNode agentTo(String... targets) {
    return agent(Map.of("done", List.of(targets)));
  }

  /**
   * A join.
   *
   * @param target where it leads
   * @return the node
   */
  public static WorkflowNode joinTo(String target) {
    return new WorkflowNode(WorkflowNodeType.JOIN, null, null, false, List.of(), null,
        Map.of("done", List.of(target)), null, null, null);
  }

  /**
   * A workflow named {@code test} that starts at its first node.
   *
   * @param idsAndNodes ids and nodes in turn
   * @return the workflow
   */
  public static WorkflowDefinition workflow(Object... idsAndNodes) {
    Map<String, WorkflowNode> nodes = new LinkedHashMap<>();
    for (int i = 0; i < idsAndNodes.length; i += 2) {
      nodes.put((String) idsAndNodes[i], (WorkflowNode) idsAndNodes[i + 1]);
    }
    return new WorkflowDefinition("test", null, nodes.keySet().iterator().next(), nodes);
  }
}
