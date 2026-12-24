package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.AgentProblem;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowName;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;
import dev.localllm.harness.application.model.WorkflowProblem;
import dev.localllm.harness.application.model.WorkflowProblem.Kind;
import dev.localllm.harness.application.port.in.CreateAgentUseCase;
import dev.localllm.harness.application.port.in.ForgetModelMemoryUseCase;
import dev.localllm.harness.application.port.in.RunSubAgentUseCase;
import dev.localllm.harness.application.port.in.SaveAnswerUseCase;
import dev.localllm.harness.application.port.in.SaveModelMemoryUseCase;
import dev.localllm.harness.application.port.out.ApprovalPort;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Checks the rules a workflow must meet to run. It looks at the workflow and the agents its nodes
 * name: whether the providers, models and tools exist is checked before a run.
 */
public class WorkflowValidator {

  private static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,64}");
  private static final String JOIN_OUTCOME = "done";
  private static final int MAX_VISITS = 20;
  /** Outcome name no author can write: it has a character outcome names may not have. */
  private static final String LIMIT_LINK = "@onLimit";
  /** Tools for the chat, the memory and the consent of the user rather than for a task. */
  static final Set<String> CHAT_TOOLS = Set.of(SaveAnswerUseCase.TOOL_NAME,
      SaveModelMemoryUseCase.TOOL_NAME, ForgetModelMemoryUseCase.TOOL_NAME,
      TurnOutputPort.CREATE_CHAT_TOOL, ApprovalPort.PRESENT_PLAN_TOOL,
      RunSubAgentUseCase.TOOL_NAME, CreateAgentUseCase.TOOL_NAME);

  private final AgentCatalog agentCatalog;
  private final AgentValidator agentValidator;

  /**
   * Creates the validator.
   *
   * @param agentCatalog finds the agents the nodes name
   * @param agentValidator finds the mistakes of those agents
   */
  public WorkflowValidator(AgentCatalog agentCatalog, AgentValidator agentValidator) {
    this.agentCatalog = agentCatalog;
    this.agentValidator = agentValidator;
  }

  /**
   * Reads the agents the nodes of a workflow name.
   *
   * @param definition the workflow, maybe a draft
   * @param workingDirectory directory of the session; {@code null} for the global agents
   * @return the agents by name, without those the session does not see
   */
  public Map<String, StoredAgent> agents(WorkflowDefinition definition,
      @Nullable Path workingDirectory) {
    Map<String, StoredAgent> agents = new LinkedHashMap<>();
    definition.nodes().values().stream().map(WorkflowNode::agent).filter(Objects::nonNull)
        .distinct().filter(AgentName::isValid)
        .forEach(name -> agentCatalog.find(new AgentName(name), workingDirectory)
            .ifPresent(agent -> agents.put(name, agent)));
    return agents;
  }

  /**
   * Finds the mistakes of a workflow.
   *
   * @param definition the workflow, maybe a draft
   * @param workingDirectory directory of the session, tells the visible agents; {@code null} for
   *     the global agents
   * @return broken rules, empty for a workflow that can run
   */
  public List<WorkflowProblem> validate(WorkflowDefinition definition,
      @Nullable Path workingDirectory) {
    return validate(definition, agents(definition, workingDirectory), workingDirectory);
  }

  /**
   * Finds the mistakes of a workflow whose agents are read already.
   *
   * @param definition the workflow, maybe a draft
   * @param agents the agents from {@link #agents}
   * @param workingDirectory directory of the session, tells the visible skills; {@code null} for
   *     the global ones
   * @return broken rules, empty for a workflow that can run
   */
  public List<WorkflowProblem> validate(WorkflowDefinition definition,
      Map<String, StoredAgent> agents, @Nullable Path workingDirectory) {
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
      checkFields(id, node, definition.nodes(), problems);
      checkAgent(id, node, agents, workingDirectory, problems);
      checkOutcomes(id, node, definition.nodes(), problems);
      checkTemplate(id, node, definition.nodes(), problems);
    });
    WorkflowDefinition linked = withLimitLinks(definition);
    checkPaths(linked, problems);
    problems.addAll(WorkflowForkRules.check(linked, agents));
    return problems;
  }

  /**
   * The workflow with each {@code onLimit} as one more outcome, so that the paths and the rules of
   * the branches see the way a run may take when a limit is used up.
   */
  private static WorkflowDefinition withLimitLinks(WorkflowDefinition definition) {
    Map<String, WorkflowNode> nodes = new LinkedHashMap<>();
    definition.nodes().forEach((id, node) -> {
      String onLimit = node.onLimit();
      // A join has no limit, so its onLimit is only reported, never taken.
      if (onLimit == null || node.type() == WorkflowNodeType.JOIN) {
        nodes.put(id, node);
        return;
      }
      Map<String, List<String>> outcomes = new LinkedHashMap<>(node.outcomes());
      outcomes.put(LIMIT_LINK, List.of(onLimit));
      nodes.put(id, new WorkflowNode(node.type(), node.agent(), node.provider(), node.model(),
          node.thinking(), node.tools(), node.prompt(), outcomes, node.maxVisits(),
          node.position(), onLimit));
    });
    return new WorkflowDefinition(definition.name(), definition.description(),
        definition.start(), nodes);
  }

  private static void checkId(String id, List<WorkflowProblem> problems) {
    if (!ID.matcher(id).matches() || WorkflowDefinition.END.equals(id)
        || WorkflowDefinition.INPUT.equals(id)) {
      problems.add(new WorkflowProblem(Kind.INVALID_NODE_ID, id, null));
    }
  }

  private static void checkFields(String id, WorkflowNode node, Map<String, WorkflowNode> nodes,
      List<WorkflowProblem> problems) {
    // An agent brings its own model, thinking and tools.
    boolean model = node.type() == WorkflowNodeType.AGENT && node.agent() == null;
    boolean join = node.type() == WorkflowNodeType.JOIN;
    checkText(id, "provider", node.provider(), model, problems);
    checkText(id, "model", node.model(), model, problems);
    checkText(id, "prompt", node.prompt(), !join, problems);
    checkUnused(id, "thinking", !model && node.thinking(), problems);
    checkUnused(id, "tools", !model && !node.tools().isEmpty(), problems);
    Integer maxVisits = node.maxVisits();
    checkUnused(id, "maxVisits", join && maxVisits != null, problems);
    if (!join && maxVisits != null && (maxVisits < 1 || maxVisits > MAX_VISITS)) {
      problems.add(
          new WorkflowProblem(Kind.INVALID_MAX_VISITS, id, String.valueOf(maxVisits)));
    }
    checkOnLimit(id, node, nodes, problems);
    node.tools().stream().filter(CHAT_TOOLS::contains).distinct()
        .forEach(tool -> problems.add(new WorkflowProblem(Kind.TOOL_NOT_ALLOWED, id, tool)));
  }

  private void checkAgent(String id, WorkflowNode node, Map<String, StoredAgent> agents,
      @Nullable Path workingDirectory, List<WorkflowProblem> problems) {
    String name = node.agent();
    if (name == null) {
      return;
    }
    if (node.type() != WorkflowNodeType.AGENT) {
      checkUnused(id, "agent", true, problems);
      return;
    }
    StoredAgent agent = agents.get(name);
    if (agent == null) {
      problems.add(new WorkflowProblem(Kind.UNKNOWN_AGENT, id, name));
      return;
    }
    AgentDefinition definition = agent.definition();
    if (definition == null || agentValidator.validate(definition, workingDirectory).stream()
        .anyMatch(AgentProblem::blocking)) {
      problems.add(new WorkflowProblem(Kind.INVALID_AGENT, id, name));
    }
  }

  private static void checkOnLimit(String id, WorkflowNode node,
      Map<String, WorkflowNode> nodes, List<WorkflowProblem> problems) {
    String onLimit = node.onLimit();
    if (onLimit == null) {
      return;
    }
    if (node.type() == WorkflowNodeType.JOIN) {
      checkUnused(id, "onLimit", true, problems);
      return;
    }
    // Only a person may let a loop go on: an agent there would reset the limits forever.
    WorkflowNode target = nodes.get(onLimit);
    if (target == null || target.type() != WorkflowNodeType.DECISION) {
      problems.add(new WorkflowProblem(Kind.INVALID_ON_LIMIT, id, onLimit));
    }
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
