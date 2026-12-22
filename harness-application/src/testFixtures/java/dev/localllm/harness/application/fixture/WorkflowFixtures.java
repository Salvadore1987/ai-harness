package dev.localllm.harness.application.fixture;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;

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
