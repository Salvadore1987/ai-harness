package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import dev.localllm.harness.application.fixture.InMemoryAgentCatalogPort;
import dev.localllm.harness.application.fixture.WorkflowFixtures;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;
import dev.localllm.harness.application.model.WorkflowProblem;
import dev.localllm.harness.application.model.WorkflowProblem.Kind;

import static dev.localllm.harness.application.fixture.WorkflowFixtures.agent;
import static dev.localllm.harness.application.fixture.WorkflowFixtures.agentDefinition;
import static dev.localllm.harness.application.fixture.WorkflowFixtures.agentNode;
import static dev.localllm.harness.application.fixture.WorkflowFixtures.agentTo;
import static dev.localllm.harness.application.fixture.WorkflowFixtures.joinTo;
import static dev.localllm.harness.application.fixture.WorkflowFixtures.workflow;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class WorkflowValidatorTest {

  private static final Path APP = Path.of("/work/app");

  private final InMemoryAgentCatalogPort agents = new InMemoryAgentCatalogPort();
  private final WorkflowValidator validator = WorkflowFixtures.validator(agents);

  @BeforeEach
  void setUp() {
    agents.save(agentDefinition("writer", null), null, null);
    agents.save(agentDefinition("reader", PermissionMode.PLAN), null, null);
    agents.save(agentDefinition("local", null), APP, null);
    agents.save(new AgentDefinition("bad", "x", "gone", "m", false, List.of(), "", null, null,
        Map.of()), null, null);
    agents.addBroken("broken", "not YAML");
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("brokenWorkflows")
  void validate_BrokenRule_ReportsOnlyIt(String name, WorkflowDefinition definition,
      List<WorkflowProblem> expected) {
    // Act
    List<WorkflowProblem> problems = validator.validate(definition, APP);

    // Assert
    assertThat(problems).as(name).containsExactlyInAnyOrderElementsOf(expected);
  }

  @Test
  void brokenWorkflows_CoverEveryRule() {
    // Act
    Set<Kind> covered = brokenWorkflows().flatMap(row -> ((List<?>) row.get()[2]).stream())
        .map(problem -> ((WorkflowProblem) problem).kind()).collect(Collectors.toSet());

    // Assert: the kinds from PROVIDER_NOT_FOUND on belong to the check before a run
    assertThat(covered).containsExactlyInAnyOrderElementsOf(
        EnumSet.range(Kind.INVALID_NAME, Kind.PARALLEL_WRITERS));
  }

  @Test
  void validate_LoopsDecisionInBranchAndForkAfterJoin_FindsNothing() {
    // Arrange: the first fork has a loop and a decision inside, its join forks again
    WorkflowNode decision = new WorkflowNode(WorkflowNodeType.DECISION, null, null, false,
        List.of(), "Ok? {{a}}", Map.of("yes", List.of("j"), "no", List.of("a")), 20, null, null);
    WorkflowNode forkingJoin = new WorkflowNode(WorkflowNodeType.JOIN, null, null, false,
        List.of(), null, Map.of("done", List.of("c", "d")), null, null, null);
    WorkflowDefinition definition = workflow("f", agentTo("a", "b"),
        "a", agent(Map.of("done", List.of("ask")), "write_file"), "ask", decision,
        "b", agent(Map.of("done", List.of("j")), "read_file", "http_fetch"), "j", forkingJoin,
        "c", agentTo("k"), "d", agentTo("k"), "k", joinTo("review"),
        "review", agent(Map.of("ok", List.of("end"), "again", List.of("f"))));

    // Act & Assert
    assertThat(validator.validate(definition, APP)).isEmpty();
  }

  @Test
  void validate_NodeReachedOnlyByOnLimit_IsReachable() {
    // Arrange
    WorkflowNode ask = new WorkflowNode(WorkflowNodeType.DECISION, null, null, false, List.of(),
        "Go on?", Map.of("yes", List.of("a"), "no", List.of("end")), null, null, null);

    // Act & Assert
    assertThat(validator.validate(workflow("a", limited("ask"), "ask", ask), APP)).isEmpty();
  }

  @Test
  void validate_WriterNextToReaders_FindsNothing() {
    // Arrange: only one branch changes files
    WorkflowDefinition agentAndModel = workflow("f", agentTo("a", "b"),
        "a", agentNode("writer", Map.of("done", List.of("j"))),
        "b", agent(Map.of("done", List.of("j")), "read_file"), "j", joinTo("end"));
    WorkflowDefinition agentAndPlan = workflow("f", agentTo("a", "b"),
        "a", agentNode("writer", Map.of("done", List.of("j"))),
        "b", agentNode("reader", Map.of("done", List.of("j"))), "j", joinTo("end"));

    // Act & Assert
    assertThat(validator.validate(agentAndModel, APP)).isEmpty();
    assertThat(validator.validate(agentAndPlan, APP)).isEmpty();
  }

  @Test
  void validate_ProjectAgent_IsKnownOnlyInItsProject() {
    // Arrange
    WorkflowDefinition definition =
        workflow("a", agentNode("local", Map.of("done", List.of("end"))));

    // Act & Assert
    assertThat(validator.validate(definition, APP)).isEmpty();
    assertThat(validator.validate(definition, null))
        .containsExactly(problem(Kind.UNKNOWN_AGENT, "a", "local"));
  }

  @Test
  void validate_AgentWithALimit_KeepsItsAgent() {
    // Arrange: the links of onLimit are checked on a copy of the nodes
    WorkflowNode limited = new WorkflowNode(WorkflowNodeType.AGENT, "writer", null, null, false,
        List.of(), "Work", Map.of("done", List.of("j")), null, null, "ask");
    WorkflowNode ask = new WorkflowNode(WorkflowNodeType.DECISION, null, null, false, List.of(),
        "Ok?", Map.of("yes", List.of("j")), null, null, null);
    WorkflowDefinition definition = workflow("f", agentTo("a", "b"), "a", limited, "ask", ask,
        "b", agentNode("writer", Map.of("done", List.of("j"))), "j", joinTo("end"));

    // Act & Assert
    assertThat(validator.validate(definition, APP))
        .containsExactly(problem(Kind.PARALLEL_WRITERS, "f", "done"));
  }

  /** An agent that ends the run and goes to {@code onLimit} when its visits are used up. */
  private static WorkflowNode limited(String onLimit) {
    return new WorkflowNode(WorkflowNodeType.AGENT, "ollama", "qwen3.5:27b", false, List.of(),
        "Work", Map.of("done", List.of("end")), null, null, onLimit);
  }

  private static Stream<Arguments> brokenWorkflows() {
    return Stream.of(
        arguments("NoNodes",
            new WorkflowDefinition("test", null, null, Map.of()),
            List.of(problem(Kind.NO_NODES, null, null))),
        arguments("InvalidName",
            new WorkflowDefinition("../x", null, "a", Map.of("a", agentTo("end"))),
            List.of(problem(Kind.INVALID_NAME, null, "../x"))),
        arguments("UnknownStart",
            new WorkflowDefinition("test", null, "b", Map.of("a", agentTo("end"))),
            List.of(problem(Kind.UNKNOWN_START, null, "b"))),
        arguments("MissingStart",
            new WorkflowDefinition("test", null, null, Map.of("a", agentTo("end"))),
            List.of(problem(Kind.UNKNOWN_START, null, null))),
        arguments("InvalidNodeId",
            workflow("A b", agentTo("end")),
            List.of(problem(Kind.INVALID_NODE_ID, "A b", null))),
        arguments("ReservedNodeId",
            workflow("input", agentTo("end")),
            List.of(problem(Kind.INVALID_NODE_ID, "input", null))),
        arguments("AgentWithoutFields",
            workflow("a", node(WorkflowNodeType.AGENT, null, null, List.of(), null)),
            List.of(problem(Kind.FIELD_REQUIRED, "a", "provider"),
                problem(Kind.FIELD_REQUIRED, "a", "model"),
                problem(Kind.FIELD_REQUIRED, "a", "prompt"))),
        arguments("DecisionWithAgentFields",
            workflow("a", node(WorkflowNodeType.DECISION, "ollama", "Ok?", List.of("glob"), 2)),
            List.of(problem(Kind.FIELD_NOT_ALLOWED, "a", "provider"),
                problem(Kind.FIELD_NOT_ALLOWED, "a", "tools"))),
        arguments("AgentWithModelFields",
            workflow("a", new WorkflowNode(WorkflowNodeType.AGENT, "writer", "ollama", "m", true,
                List.of("read_file"), "Work", Map.of("done", List.of("end")), null, null, null)),
            List.of(problem(Kind.FIELD_NOT_ALLOWED, "a", "provider"),
                problem(Kind.FIELD_NOT_ALLOWED, "a", "model"),
                problem(Kind.FIELD_NOT_ALLOWED, "a", "thinking"),
                problem(Kind.FIELD_NOT_ALLOWED, "a", "tools"))),
        arguments("DecisionWithAnAgent",
            workflow("a", new WorkflowNode(WorkflowNodeType.DECISION, "writer", null, null, false,
                List.of(), "Ok?", Map.of("done", List.of("end")), null, null, null)),
            List.of(problem(Kind.FIELD_NOT_ALLOWED, "a", "agent"))),
        arguments("UnknownAgents",
            workflow("a", agentNode("gone", Map.of("done", List.of("b"))),
                "b", agentNode("../evil", Map.of("done", List.of("end")))),
            List.of(problem(Kind.UNKNOWN_AGENT, "a", "gone"),
                problem(Kind.UNKNOWN_AGENT, "b", "../evil"))),
        arguments("InvalidAgents",
            workflow("a", agentNode("bad", Map.of("done", List.of("b"))),
                "b", agentNode("broken", Map.of("done", List.of("end")))),
            List.of(problem(Kind.INVALID_AGENT, "a", "bad"),
                problem(Kind.INVALID_AGENT, "b", "broken"))),
        arguments("TwoAgentsInBranches",
            workflow("f", agentTo("a", "b"),
                "a", agentNode("writer", Map.of("done", List.of("j"))),
                "b", agentNode("writer", Map.of("done", List.of("j"))), "j", joinTo("end")),
            List.of(problem(Kind.PARALLEL_WRITERS, "f", "done"))),
        arguments("TooManyVisits",
            workflow("a", node(WorkflowNodeType.DECISION, null, "Ok?", List.of(), 21)),
            List.of(problem(Kind.INVALID_MAX_VISITS, "a", "21"))),
        arguments("NoVisits",
            workflow("a", node(WorkflowNodeType.DECISION, null, "Ok?", List.of(), 0)),
            List.of(problem(Kind.INVALID_MAX_VISITS, "a", "0"))),
        arguments("OnLimitToItself",
            workflow("a", limited("a")),
            List.of(problem(Kind.INVALID_ON_LIMIT, "a", "a"))),
        arguments("OnLimitToAnAgent",
            workflow("a", agentTo("b"), "b", limited("a")),
            List.of(problem(Kind.INVALID_ON_LIMIT, "b", "a"))),
        arguments("OnLimitToNothing",
            workflow("a", limited("x")),
            List.of(problem(Kind.INVALID_ON_LIMIT, "a", "x"))),
        arguments("OnLimitOfAJoin",
            workflow("f", agentTo("a", "b"), "a", agentTo("j"), "b", agentTo("j"), "j",
                new WorkflowNode(WorkflowNodeType.JOIN, null, null, false, List.of(), null,
                    Map.of("done", List.of("end")), null, null, "a")),
            List.of(problem(Kind.FIELD_NOT_ALLOWED, "j", "onLimit"))),
        arguments("OnLimitIntoABranch",
            workflow("f", agentTo("a", "b"),
                "a", new WorkflowNode(WorkflowNodeType.DECISION, null, null, false, List.of(),
                    "Ok?", Map.of("done", List.of("j")), null, null, null),
                "b", agentTo("j"), "j", joinTo("c"), "c", limited("a")),
            List.of(problem(Kind.BRANCH_ENTERED_FROM_OUTSIDE, "a", "c"))),
        arguments("ChatTool",
            workflow("a", agent(Map.of("done", List.of("end")), "save_answer",
                "agent_run", "agent_create")),
            List.of(problem(Kind.TOOL_NOT_ALLOWED, "a", "save_answer"),
                problem(Kind.TOOL_NOT_ALLOWED, "a", "agent_run"),
                problem(Kind.TOOL_NOT_ALLOWED, "a", "agent_create"))),
        arguments("NoOutcomes",
            workflow("a", agent(Map.of())),
            List.of(problem(Kind.NO_OUTCOMES, "a", null),
                problem(Kind.NO_PATH_TO_END, "a", null))),
        arguments("InvalidOutcome",
            workflow("a", agent(Map.of("Не то", List.of("end")))),
            List.of(problem(Kind.INVALID_OUTCOME, "a", "Не то"))),
        arguments("OutcomeWithoutTarget",
            workflow("a", agent(Map.of("done", List.of("end"), "bad", List.of()))),
            List.of(problem(Kind.OUTCOME_WITHOUT_TARGET, "a", "bad"))),
        arguments("DuplicateTarget",
            workflow("a", agentTo("end", "end")),
            List.of(problem(Kind.DUPLICATE_TARGET, "a", "end"))),
        arguments("UnknownTarget",
            workflow("a", agent(Map.of("done", List.of("end"), "bad", List.of("x")))),
            List.of(problem(Kind.UNKNOWN_TARGET, "a", "x"))),
        arguments("UnknownTemplateName",
            workflow("a", node(WorkflowNodeType.DECISION, null, "{{input}} {{a}} {{x}}", List.of(),
                null)),
            List.of(problem(Kind.UNKNOWN_TEMPLATE_NAME, "a", "x"))),
        arguments("UnreachableNode",
            workflow("a", agentTo("end"), "b", agentTo("end")),
            List.of(problem(Kind.UNREACHABLE, "b", null))),
        arguments("EndlessLoop",
            workflow("a", agentTo("b"), "b", agentTo("a")),
            List.of(problem(Kind.NO_PATH_TO_END, "a", null),
                problem(Kind.NO_PATH_TO_END, "b", null))),
        arguments("JoinWithOtherOutcome",
            workflow("f", agentTo("a", "b"), "a", agentTo("j"), "b", agentTo("j"), "j",
                new WorkflowNode(WorkflowNodeType.JOIN, null, null, false, List.of(), null,
                Map.of("ready", List.of("end")), null, null, null)),
            List.of(problem(Kind.INVALID_JOIN_OUTCOMES, "j", null))),
        arguments("EmptyBranch",
            workflow("f", agentTo("a", "j"), "a", agentTo("j"), "j", joinTo("end")),
            List.of(problem(Kind.EMPTY_BRANCH, "f", "done"))),
        arguments("BranchToEnd",
            workflow("f", agentTo("a", "end"), "a", agentTo("j"), "j", joinTo("end")),
            List.of(problem(Kind.BRANCH_LEAVES_FORK, "f", "done"))),
        arguments("BranchBackToFork",
            workflow("f", agentTo("a", "b"), "a", agentTo("j"),
            "b", agent(Map.of("done", List.of("j"), "again", List.of("f"))), "j", joinTo("end")),
            List.of(problem(Kind.BRANCH_LEAVES_FORK, "f", "done"))),
        arguments("NestedFork",
            workflow("f", agentTo("a", "b"), "a", agentTo("c", "d"), "b", agentTo("j"),
            "c", agentTo("k"), "d", agentTo("k"), "k", joinTo("e"), "e", agentTo("j"),
            "j", joinTo("end")),
            List.of(problem(Kind.NESTED_FORK, "f", "done"))),
        arguments("SharedNode",
            workflow("f", agentTo("a", "b"), "a", agentTo("c"), "b", agentTo("c"),
            "c", agentTo("j"), "j", joinTo("end")),
            List.of(problem(Kind.SHARED_BRANCH_NODE, "f", "done"))),
        arguments("TwoJoins",
            workflow("f", agentTo("a", "b"), "a", agentTo("j"), "b", agentTo("k"),
            "j", joinTo("end"), "k", joinTo("end")),
            List.of(problem(Kind.BRANCHES_DO_NOT_MEET, "f", "done"))),
        arguments("BranchEntered",
            workflow("s", agent(Map.of("fork", List.of("f"), "skip", List.of("a"))),
            "f", agentTo("a", "b"), "a", agentTo("j"), "b", agentTo("j"), "j", joinTo("end")),
            List.of(problem(Kind.BRANCH_ENTERED_FROM_OUTSIDE, "a", "s"))),
        arguments("StartInBranch",
            new WorkflowDefinition("test", null, "a", Map.of(
            "f", agentTo("a", "b"), "a", agentTo("j"), "b", agentTo("j"),
            "j", joinTo("x"), "x", agent(Map.of("done", List.of("end"), "more", List.of("f"))))),
            List.of(problem(Kind.BRANCH_ENTERED_FROM_OUTSIDE, "a", null))),
        arguments("JoinEntered",
            workflow("s", agent(Map.of("fork", List.of("f"), "skip", List.of("j"))),
            "f", agentTo("a", "b"), "a", agentTo("j"), "b", agentTo("j"), "j", joinTo("end")),
            List.of(problem(Kind.JOIN_ENTERED_FROM_OUTSIDE, "j", "s"))),
        arguments("JoinWithoutFork",
            workflow("a", agentTo("j"), "j", joinTo("end")),
            List.of(problem(Kind.JOIN_WITHOUT_FORK, "j", null))),
        arguments("TwoWriters",
            workflow("f", agentTo("a", "b"), "a", agent(Map.of("done", List.of("j")), "edit_file"),
            "b", agent(Map.of("done", List.of("j")), "mcp__db__query"), "j", joinTo("end")),
            List.of(problem(Kind.PARALLEL_WRITERS, "f", "done"))));
  }

  private static WorkflowNode node(WorkflowNodeType type, @Nullable String provider,
      @Nullable String prompt, List<String> tools, @Nullable Integer maxVisits) {
    return new WorkflowNode(type, provider, null, false, tools, prompt,
        Map.of("done", List.of("end")), maxVisits, null, null);
  }

  private static WorkflowProblem problem(Kind kind, @Nullable String node,
      @Nullable String detail) {
    return new WorkflowProblem(kind, node, detail);
  }
}
