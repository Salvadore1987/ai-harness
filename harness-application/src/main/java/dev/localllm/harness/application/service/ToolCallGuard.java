package dev.localllm.harness.application.service;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.command.RunSubAgentCommand;
import dev.localllm.harness.application.dto.query.NewAgentCriteria;
import dev.localllm.harness.application.exception.HarnessException;
import dev.localllm.harness.application.model.AgentFile;
import dev.localllm.harness.application.model.AgentProfile;
import dev.localllm.harness.application.model.AgentSeat;
import dev.localllm.harness.application.model.AgentTree;
import dev.localllm.harness.application.model.ApprovalDecision;
import dev.localllm.harness.application.model.ApprovalReason;
import dev.localllm.harness.application.model.ApprovalRequest;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.PermissionRule;
import dev.localllm.harness.application.model.PermissionRules;
import dev.localllm.harness.application.model.ReadingTools;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.ToolTurn;
import dev.localllm.harness.application.port.in.CreateAgentUseCase;
import dev.localllm.harness.application.port.in.RunSubAgentUseCase;
import dev.localllm.harness.application.port.in.SaveAnswerUseCase;
import dev.localllm.harness.application.port.out.ApprovalPort;
import dev.localllm.harness.application.port.out.PermissionSettingsPort;
import dev.localllm.harness.application.port.out.ToolCallInspectorPort;
import dev.localllm.harness.application.port.out.ToolExecutorPort;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Runs the tool calls that the permission mode of the turn allows, asks the user about the ones
 * that need consent and refuses the rest (ADR-015).
 *
 * <p>Both ways to run a turn execute their calls here: {@link ToolLoop} and the gateway of the
 * agent engines. A refused call becomes a failed result, so the model can go on without it.
 * Calls may come from several threads; questions are asked one at a time, also those of the
 * agents of a turn, which share an {@link AgentTree}. An approved plan and the consent to all
 * edits move the rest of the turn to the mode the user chose. An agent takes the right to change
 * files before its first change and leaves its seat while the agents it called work
 * ({@link AgentPlace}).
 */
public class ToolCallGuard {

  private static final Set<String> EDIT_TOOLS =
      Set.of("write_file", "edit_file", SaveAnswerUseCase.TOOL_NAME);

  private static final String PLAN_REFUSAL = "Not executed: the session is in plan mode, which "
      + "only reads the project. Finish the plan without changing anything and call "
      + ApprovalPort.PRESENT_PLAN_TOOL + ".";
  private static final String AGENT_PLAN_REFUSAL = "Not executed: you work in plan mode, which "
      + "only reads the project. Finish the task without changing anything and write the result "
      + "as your answer.";
  private static final String PLAN_REJECTED = "The user did not approve the plan and wants it "
      + "changed. Stay in plan mode, revise the plan and call "
      + ApprovalPort.PRESENT_PLAN_TOOL + " again.";
  private static final String PLAN_REJECTED_SILENTLY =
      "The user did not approve the plan. Ask what to change.";
  private static final String PLAN_NOT_ASKED = "The user could not be asked to approve the plan. "
      + "Write the plan as your answer and change nothing.";
  private static final String REJECTED = "Not executed: the user rejected this call.";
  private static final String CANCELLED = "Cancelled by the user before execution";
  private static final String NO_NEW_AGENTS = "Not executed: agents cannot be created here.";
  private static final String NOT_ASKED =
      "Not executed: the call needs the consent of the user, who could not be asked.";

  private final ToolExecutorPort toolExecutorPort;
  private final ToolCallInspectorPort inspectorPort;
  private final PermissionSettingsPort settingsPort;
  private final ApprovalPort approvalPort;
  private final TurnCancellation cancellation;
  private final @Nullable RunSubAgentUseCase subAgents;
  private final @Nullable CreateAgentUseCase createAgent;
  private final AgentParallelLimit limit;
  private final @Nullable AgentPlace place;
  private volatile @Nullable ChosenMode chosenMode;
  private @Nullable TurnAgents turnAgents;

  /**
   * Creates the guard of turns that call no agents.
   *
   * @param toolExecutorPort executes the allowed calls
   * @param inspectorPort tells what a call touches
   * @param settingsPort permission rules of the project
   * @param approvalPort asks the user
   * @param cancellation cancellation request of the turn, which also ends a question
   */
  public ToolCallGuard(ToolExecutorPort toolExecutorPort, ToolCallInspectorPort inspectorPort,
      PermissionSettingsPort settingsPort, ApprovalPort approvalPort,
      TurnCancellation cancellation) {
    this(toolExecutorPort, inspectorPort, settingsPort, approvalPort, cancellation, null,
        null, new AgentParallelLimit(1), null);
  }

  /**
   * Creates the guard of turns that may call agents.
   *
   * @param toolExecutorPort executes the allowed calls
   * @param inspectorPort tells what a call touches
   * @param settingsPort permission rules of the project
   * @param approvalPort asks the user
   * @param cancellation cancellation request of the turn, which also ends a question
   * @param subAgents runs the agents of {@code agent_run}
   * @param createAgent checks the agents of {@code agent_create}
   * @param limit how many of them work at a time
   */
  public ToolCallGuard(ToolExecutorPort toolExecutorPort, ToolCallInspectorPort inspectorPort,
      PermissionSettingsPort settingsPort, ApprovalPort approvalPort,
      TurnCancellation cancellation, RunSubAgentUseCase subAgents,
      CreateAgentUseCase createAgent, AgentParallelLimit limit) {
    this(toolExecutorPort, inspectorPort, settingsPort, approvalPort, cancellation, subAgents,
        createAgent, limit, null);
  }

  /**
   * Creates the guard of an agent: one that a turn has called, or that of a workflow node.
   *
   * @param toolExecutorPort executes the allowed calls
   * @param inspectorPort tells what a call touches
   * @param settingsPort permission rules of the project
   * @param approvalPort asks the user
   * @param cancellation cancellation request of the agent, which also ends a question
   * @param subAgents runs the agents this one calls
   * @param place seat of the agent and its right to change files
   */
  ToolCallGuard(ToolExecutorPort toolExecutorPort, ToolCallInspectorPort inspectorPort,
      PermissionSettingsPort settingsPort, ApprovalPort approvalPort,
      TurnCancellation cancellation, RunSubAgentUseCase subAgents, AgentPlace place) {
    // The tree of the agent has its limit already.
    this(toolExecutorPort, inspectorPort, settingsPort, approvalPort, cancellation, subAgents,
        null, new AgentParallelLimit(1), place);
  }

  private ToolCallGuard(ToolExecutorPort toolExecutorPort, ToolCallInspectorPort inspectorPort,
      PermissionSettingsPort settingsPort, ApprovalPort approvalPort,
      TurnCancellation cancellation, @Nullable RunSubAgentUseCase subAgents,
      @Nullable CreateAgentUseCase createAgent, AgentParallelLimit limit,
      @Nullable AgentPlace place) {
    this.toolExecutorPort = toolExecutorPort;
    this.inspectorPort = inspectorPort;
    this.settingsPort = settingsPort;
    this.approvalPort = approvalPort;
    this.cancellation = cancellation;
    this.subAgents = subAgents;
    this.createAgent = createAgent;
    this.limit = limit;
    this.place = place;
  }

  /**
   * Executes a call if it is allowed, after a question to the user where one is needed.
   *
   * @param turn turn of the call
   * @param tool the called tool
   * @param call the call
   * @return result of the tool, or a failed result that tells the model why it did not run
   */
  public ToolResult execute(ToolTurn turn, ToolSpec tool, ToolCall call) {
    return prepare(turn, tool, call).get();
  }

  /**
   * Does what has to follow the order of the calls: checks a call, asks the user where needed
   * and queues an agent for its seat.
   *
   * @param turn turn of the call
   * @param tool the called tool
   * @param call the call
   * @return executes the call; to be called once, on any thread
   */
  Supplier<ToolResult> prepare(ToolTurn turn, ToolSpec tool, ToolCall call) {
    Verdict verdict = verdict(turn, tool, call);
    String refusal = switch (verdict.outcome()) {
      case RUN, REFUSE -> verdict.refusal();
      case ASK -> ask(turn, tool, call);
    };
    if (refusal != null) {
      return () -> ToolResult.rejected(call, refusal);
    }
    return subAgents != null && runsAgent(tool)
        ? prepareAgent(subAgents, subAgentCommand(turn, call)) : () -> run(turn, tool, call);
  }

  /**
   * Tells whether the calls of a tool run agents, so that they can run side by side.
   *
   * @param tool the tool
   * @return whether it is {@code agent_run}
   */
  static boolean runsAgent(ToolSpec tool) {
    return tool.source() == ToolSource.BUILTIN
        && RunSubAgentUseCase.TOOL_NAME.equals(tool.name());
  }

  /** An agent and a workflow node have no {@code present_plan} to finish the plan with. */
  private static String planRefusal(ToolTurn turn) {
    return turn.profile() == null ? PLAN_REFUSAL : AGENT_PLAN_REFUSAL;
  }

  private ToolResult run(ToolTurn turn, ToolSpec tool, ToolCall call) {
    List<String> writers = List.of();
    if (place != null && mayChangeFiles(tool)) {
      try {
        writers = place.acquireWriting();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return ToolResult.rejected(call, CANCELLED);
      } catch (CancellationException e) {
        return ToolResult.rejected(call, CANCELLED);
      }
    }
    AgentProfile profile = turn.profile();
    ToolResult result = toolExecutorPort.execute(call, turn.sessionId(), turn.workingDirectory(),
        profile == null ? null : profile.ownMemory());
    return writers.isEmpty() ? result : new ToolResult(result.callId(), result.toolName(),
        "[Before this call ran, it waited for other agents that may have changed files: "
            + writers.stream().distinct().collect(Collectors.joining(", "))
            + ". What you read earlier may be out of date.]\n" + result.output(),
        result.error(), result.truncated(), result.duration());
  }

  private static boolean mayChangeFiles(ToolSpec tool) {
    return tool.source() != ToolSource.BUILTIN || !runsInEveryMode(tool.name());
  }

  private Supplier<ToolResult> prepareAgent(RunSubAgentUseCase agents,
      RunSubAgentCommand command) {
    if (place != null) {
      place.leave();
    }
    CompletableFuture<Void> seat = command.seat().take();
    return () -> {
      try {
        cancellation.await(seat);
        return agents.execute(command);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return ToolResult.rejected(command.call(), CANCELLED);
      } catch (CancellationException e) {
        return ToolResult.rejected(command.call(), CANCELLED);
      } catch (ExecutionException e) {
        throw new IllegalStateException(e);
      } finally {
        command.seat().close();
        if (place != null) {
          place.goOn();
        }
      }
    };
  }

  /** The agents of an earlier turn have ended, so only the tree of the last one is kept. */
  @SuppressWarnings("ReferenceEquality") // the same message may be sent again
  private synchronized AgentTree tree(ToolTurn turn) {
    if (place != null) {
      return place.tree();
    }
    if (turnAgents == null || turnAgents.turn() != turn) {
      turnAgents = new TurnAgents(turn, new AgentTree(limit.get()));
    }
    return turnAgents.tree();
  }

  /** The user may have changed the mode inside the turn, and only the guard knows it. */
  private RunSubAgentCommand subAgentCommand(ToolTurn turn, ToolCall call) {
    return new RunSubAgentCommand(
        turn.sessionId(), turn.workingDirectory(), mode(turn), call,
        new AgentSeat(tree(turn)));
  }

  private Verdict verdict(ToolTurn turn, ToolSpec tool, ToolCall call) {
    // A tool of an MCP server may have any name, so only the built-in ones are known by it.
    String known = tool.source() == ToolSource.BUILTIN ? tool.name() : "";
    boolean fetch = ReadingTools.FETCH.equals(known);
    if (!fetch && runsInEveryMode(known)) {
      return Verdict.RUN;
    }
    if (RunSubAgentUseCase.TOOL_NAME.equals(known)) {
      return agentVerdict(turn, call);
    }
    if (CreateAgentUseCase.TOOL_NAME.equals(known)) {
      return newAgentVerdict(turn, call);
    }
    if (ApprovalPort.PRESENT_PLAN_TOOL.equals(known)) {
      return planVerdict(turn, call);
    }
    if (mode(turn) == PermissionMode.PLAN && !fetch) {
      return Verdict.refuse(planRefusal(turn));
    }
    return changeVerdict(turn, tool, known, call);
  }

  /** Checks a call that may change something against the mode and the rules of the project. */
  private Verdict changeVerdict(ToolTurn turn, ToolSpec tool, String known, ToolCall call) {
    if (EDIT_TOOLS.contains(known)) {
      return editVerdict(turn, call);
    }
    if (PermissionRule.COMMAND_TOOL.equals(known)) {
      return commandVerdict(turn, call);
    }
    return modeVerdict(turn, tool.name(), null);
  }

  private static boolean runsInEveryMode(String tool) {
    return ReadingTools.NAMES.contains(tool) || TurnTools.MEMORY_TOOLS.contains(tool)
        || TurnOutputPort.CREATE_CHAT_TOOL.equals(tool) || NodeTools.OUTCOME_TOOL.equals(tool);
  }

  /** Neither the permission mode nor a rule of the project replaces this consent. */
  private Verdict agentVerdict(ToolTurn turn, ToolCall call) {
    boolean ask = !turn.agentAutostart() && subAgents != null
        && subAgents.canRun(subAgentCommand(turn, call))
        && inspectorPort.agentTask(call)
            .filter(task -> names(turn.userText(), task.agent())).isEmpty();
    return ask ? Verdict.ask(ApprovalReason.AGENT_RUN, null) : Verdict.RUN;
  }

  /**
   * Neither the permission mode nor a rule of the project replaces this consent. An agent that
   * cannot be created never reaches the tool: it could become valid before the tool runs.
   */
  private Verdict newAgentVerdict(ToolTurn turn, ToolCall call) {
    if (createAgent == null) {
      return Verdict.refuse(NO_NEW_AGENTS);
    }
    try {
      return Verdict.ask(createAgent.preview(
          new NewAgentCriteria(call, turn.workingDirectory())));
    } catch (HarnessException e) {
      return Verdict.refuse(String.valueOf(e.getMessage()));
    }
  }

  /** Whether the text has the name as a word of its own, not as a part of a word or of a path. */
  private static boolean names(String text, String agent) {
    return Pattern.compile("(?<![\\p{L}\\p{N}_./\\\\-])" + Pattern.quote(agent)
        + "(?![\\p{L}\\p{N}_/\\\\-]|\\.[\\p{L}\\p{N}])").matcher(text).find();
  }

  private Verdict planVerdict(ToolTurn turn, ToolCall call) {
    // The tool itself rejects an empty plan, there is nothing to ask about.
    return mode(turn) == PermissionMode.PLAN && !inspectorPort.plan(call).orElse("").isBlank()
        ? Verdict.ask(ApprovalReason.PLAN, null) : Verdict.RUN;
  }

  private Verdict editVerdict(ToolTurn turn, ToolCall call) {
    return switch (inspectorPort.location(call, turn.workingDirectory())) {
      case OUTSIDE -> Verdict.ask(ApprovalReason.OUTSIDE_PROJECT, null);
      case PERMISSION_SETTINGS -> Verdict.ask(ApprovalReason.PERMISSION_SETTINGS, null);
      case PROJECT -> mode(turn) == PermissionMode.MANUAL
          && !rules(turn).allows(call.name(), null)
          ? Verdict.ask(ApprovalReason.MODE, null) : Verdict.RUN;
    };
  }

  private Verdict commandVerdict(ToolTurn turn, ToolCall call) {
    // Arguments that cannot be read are not a command the rules can judge.
    String command = inspectorPort.command(call).orElse("");
    return command.isBlank() || rules(turn).isDangerous(command)
        ? Verdict.ask(ApprovalReason.DANGEROUS_COMMAND, null)
        : modeVerdict(turn, call.name(), command);
  }

  private Verdict modeVerdict(ToolTurn turn, String toolName, @Nullable String command) {
    return mode(turn) == PermissionMode.AUTO || rules(turn).allows(toolName, command)
        ? Verdict.RUN
        : Verdict.ask(ApprovalReason.MODE, PermissionRules.exactRule(toolName, command));
  }

  /** Mode of the turn, or the one the user chose when they answered a question of it. */
  @SuppressWarnings("ReferenceEquality") // the same message may be sent again in plan mode
  private PermissionMode mode(ToolTurn turn) {
    ChosenMode chosen = chosenMode;
    return chosen != null && chosen.turn() == turn ? chosen.mode() : turn.permissionMode();
  }

  private PermissionRules rules(ToolTurn turn) {
    return settingsPort.load(turn.workingDirectory());
  }

  /** Asks about the call; returns why it must not run, or {@code null} if it may. */
  private @Nullable String ask(ToolTurn turn, ToolSpec tool, ToolCall call) {
    ReentrantLock questions = tree(turn).questions();
    try {
      questions.lockInterruptibly();
      try {
        // The answer to the previous question may have allowed this call as well.
        Verdict verdict = verdict(turn, tool, call);
        if (verdict.reason() == null) {
          return verdict.refusal();
        }
        if (cancellation.isRequested()) {
          return CANCELLED;
        }
        ApprovalRequest request = new ApprovalRequest(
            turn.sessionId(), turn.workingDirectory(), call, verdict.reason(), verdict.rule(),
            null, verdict.agentFile());
        return apply(turn, request, cancellation.await(approvalPort.request(request)));
      } finally {
        questions.unlock();
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return CANCELLED;
    } catch (CancellationException e) {
      return CANCELLED;
    } catch (ExecutionException e) {
      return ApprovalPort.PRESENT_PLAN_TOOL.equals(call.name()) ? PLAN_NOT_ASKED : NOT_ASKED;
    }
  }

  private @Nullable String apply(
      ToolTurn turn, ApprovalRequest request, ApprovalDecision decision) {
    if (request.reason() == ApprovalReason.PLAN) {
      return applyToPlan(turn, decision);
    }
    if (decision.answer() == ApprovalDecision.Answer.REJECT) {
      return decision.comment().isBlank() ? REJECTED : REJECTED + " " + decision.comment();
    }
    if (decision.answer() == ApprovalDecision.Answer.ALWAYS_ALLOW
        && request.alwaysRule() != null) {
      settingsPort.allow(turn.workingDirectory(), request.alwaysRule());
    }
    // The guard of an agent has a place; the rights of an agent do not change with an answer.
    if (decision.answer() == ApprovalDecision.Answer.ALLOW_EDITS && place == null
        && request.editsOffered()) {
      chosenMode = new ChosenMode(turn, PermissionMode.ACCEPT_EDITS);
    }
    return null;
  }

  private @Nullable String applyToPlan(ToolTurn turn, ApprovalDecision decision) {
    PermissionMode chosen = decision.planMode();
    if (chosen == null) {
      return decision.comment().isBlank()
          ? PLAN_REJECTED_SILENTLY : PLAN_REJECTED + " " + decision.comment();
    }
    chosenMode = new ChosenMode(turn, chosen);
    return null;
  }

  /** The turn whose mode the user changed last and the mode it goes on in. */
  private record ChosenMode(ToolTurn turn, PermissionMode mode) {
  }

  /** The turn that ran last and what its agents share. */
  private record TurnAgents(ToolTurn turn, AgentTree tree) {
  }

  private enum Outcome { RUN, ASK, REFUSE }

  /**
   * Outcome of the check; a question has a reason and maybe a rule that stops the next ones or
   * the file of a new agent, a refusal tells the model why.
   */
  private record Verdict(Outcome outcome, @Nullable ApprovalReason reason,
      @Nullable PermissionRule rule, @Nullable AgentFile agentFile, @Nullable String refusal) {

    private static final Verdict RUN = new Verdict(Outcome.RUN, null, null, null, null);

    private static Verdict refuse(String refusal) {
      return new Verdict(Outcome.REFUSE, null, null, null, refusal);
    }

    private static Verdict ask(AgentFile agentFile) {
      return new Verdict(Outcome.ASK, ApprovalReason.AGENT_CREATE, null, agentFile, null);
    }

    private static Verdict ask(ApprovalReason reason, @Nullable PermissionRule rule) {
      return new Verdict(Outcome.ASK, reason, rule, null, null);
    }
  }
}
