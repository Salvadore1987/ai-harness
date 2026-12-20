package dev.localllm.harness.application.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowName;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;
import dev.localllm.harness.application.model.WorkflowProblem;
import dev.localllm.harness.application.model.WorkflowProblem.Kind;
import dev.localllm.harness.application.port.in.ForgetModelMemoryUseCase;
import dev.localllm.harness.application.port.in.SaveAnswerUseCase;
import dev.localllm.harness.application.port.in.SaveModelMemoryUseCase;
import dev.localllm.harness.application.port.out.ApprovalPort;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Checks the rules a workflow must meet to run. It looks at the workflow alone: whether its
 * providers, models and tools exist is checked before a run.
 */
public class WorkflowValidator {

  private static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,64}");
  private static final String JOIN_OUTCOME = "done";
  private static final int MAX_VISITS = 20;
  /** Tools for the chat, the memory and the consent of the user rather than for a task. */
  private static final Set<String> CHAT_TOOLS = Set.of(SaveAnswerUseCase.TOOL_NAME,
      SaveModelMemoryUseCase.TOOL_NAME, ForgetModelMemoryUseCase.TOOL_NAME,
      TurnOutputPort.CREATE_CHAT_TOOL, ApprovalPort.PRESENT_PLAN_TOOL);

  /**
   * Finds the mistakes of a workflow.
   *
   * @param definition the workflow, maybe a draft
   * @return broken rules, empty for a workflow that can run
   */
  public List<WorkflowProblem> validate(WorkflowDefinition definition) {
    List<WorkflowProblem> problems = new ArrayList<>();
    if (!WorkflowName.isValid(definition.name())) {
      problems.add(new WorkflowProblem(Kind.INVALID_NAME, null, definition.name()));
    }
    if (definition.nodes().isEmpty()) {
      problems.add(new WorkflowProblem(Kind.NO_NODES, null, null));
      return problems;
    }
    definition.nodes().forEach((id, node) -> {
      checkId(id, problems);
      checkFields(id, node, problems);
      checkOutcomes(id, node, definition.nodes(), problems);
      checkTemplate(id, node, definition.nodes(), problems);
    });
    checkPaths(definition, problems);
    problems.addAll(WorkflowForkRules.check(definition));
    return problems;
  }

  private static void checkId(String id, List<WorkflowProblem> problems) {
    if (!ID.matcher(id).matches() || WorkflowDefinition.END.equals(id)
        || WorkflowDefinition.INPUT.equals(id)) {
      problems.add(new WorkflowProblem(Kind.INVALID_NODE_ID, id, null));
    }
  }

  private static void checkFields(String id, WorkflowNode node, List<WorkflowProblem> problems) {
    boolean agent = node.type() == WorkflowNodeType.AGENT;
    boolean join = node.type() == WorkflowNodeType.JOIN;
    checkText(id, "provider", node.provider(), agent, problems);
    checkText(id, "model", node.model(), agent, problems);
    checkText(id, "prompt", node.prompt(), !join, problems);
    checkUnused(id, "thinking", !agent && node.thinking(), problems);
    checkUnused(id, "tools", !agent && !node.tools().isEmpty(), problems);
    Integer maxVisits = node.maxVisits();
    checkUnused(id, "maxVisits", join && maxVisits != null, problems);
    if (!join && maxVisits != null && (maxVisits < 1 || maxVisits > MAX_VISITS)) {
      problems.add(
          new WorkflowProblem(Kind.INVALID_MAX_VISITS, id, String.valueOf(maxVisits)));
    }
    node.tools().stream().filter(CHAT_TOOLS::contains).distinct()
        .forEach(tool -> problems.add(new WorkflowProblem(Kind.TOOL_NOT_ALLOWED, id, tool)));
  }

  private static void checkText(String id, String field, @Nullable String value, boolean used,
      List<WorkflowProblem> problems) {
    boolean missing = value == null || value.isBlank();
    if (used && missing) {
      problems.add(new WorkflowProblem(Kind.FIELD_REQUIRED, id, field));
    }
    checkUnused(id, field, !used && !missing, problems);
  }

  private static void checkUnused(String id, String field, boolean unused,
      List<WorkflowProblem> problems) {
    if (unused) {
      problems.add(new WorkflowProblem(Kind.FIELD_NOT_ALLOWED, id, field));
    }
  }

  private static void checkOutcomes(String id, WorkflowNode node,
      Map<String, WorkflowNode> nodes, List<WorkflowProblem> problems) {
    if (node.outcomes().isEmpty()) {
      problems.add(new WorkflowProblem(Kind.NO_OUTCOMES, id, null));
    } else if (node.type() == WorkflowNodeType.JOIN
        && !node.outcomes().keySet().equals(Set.of(JOIN_OUTCOME))) {
      problems.add(new WorkflowProblem(Kind.INVALID_JOIN_OUTCOMES, id, null));
    }
    node.outcomes().forEach((outcome, targets) -> {
      if (!ID.matcher(outcome).matches()) {
        problems.add(new WorkflowProblem(Kind.INVALID_OUTCOME, id, outcome));
      }
      if (targets.isEmpty()) {
        problems.add(new WorkflowProblem(Kind.OUTCOME_WITHOUT_TARGET, id, outcome));
      }
      checkTargets(id, targets, nodes, problems);
    });
  }

  private static void checkTargets(String id, List<String> targets,
      Map<String, WorkflowNode> nodes, List<WorkflowProblem> problems) {
    Set<String> seen = new HashSet<>();
    for (String target : targets) {
      if (!seen.add(target)) {
        problems.add(new WorkflowProblem(Kind.DUPLICATE_TARGET, id, target));
      } else if (!WorkflowDefinition.END.equals(target) && !nodes.containsKey(target)) {
        problems.add(new WorkflowProblem(Kind.UNKNOWN_TARGET, id, target));
      }
    }
  }

  private static void checkTemplate(String id, WorkflowNode node,
      Map<String, WorkflowNode> nodes, List<WorkflowProblem> problems) {
    String prompt = node.prompt();
    if (prompt != null) {
      new PromptTemplate(prompt).names().stream()
          .filter(name -> !WorkflowDefinition.INPUT.equals(name) && !nodes.containsKey(name))
          .forEach(name ->
              problems.add(new WorkflowProblem(Kind.UNKNOWN_TEMPLATE_NAME, id, name)));
    }
  }

  private static void checkPaths(WorkflowDefinition definition, List<WorkflowProblem> problems) {
    WorkflowGraph graph = new WorkflowGraph(definition.nodes());
    Set<String> ids = definition.nodes().keySet();
    String start = definition.start();
    if (start == null || !ids.contains(start)) {
      problems.add(new WorkflowProblem(Kind.UNKNOWN_START, null, start));
    } else {
      Set<String> reached = graph.reachable(start, id -> false);
      ids.stream().filter(id -> !reached.contains(id))
          .forEach(id -> problems.add(new WorkflowProblem(Kind.UNREACHABLE, id, null)));
    }
    ids.stream()
        .filter(id -> !graph.reachable(id, next -> false).contains(WorkflowDefinition.END))
        .forEach(id -> problems.add(new WorkflowProblem(Kind.NO_PATH_TO_END, id, null)));
  }
}
