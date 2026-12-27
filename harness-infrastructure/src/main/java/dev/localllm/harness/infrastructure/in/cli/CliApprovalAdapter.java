package dev.localllm.harness.infrastructure.in.cli;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import org.jline.terminal.Terminal;
import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStringBuilder;
import org.jline.utils.AttributedStyle;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.AgentFile;
import dev.localllm.harness.application.model.ApprovalDecision;
import dev.localllm.harness.application.model.ApprovalReason;
import dev.localllm.harness.application.model.ApprovalRequest;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.PermissionRule;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.port.out.ApprovalPort;
import dev.localllm.harness.infrastructure.config.DisplayOptions;
import dev.localllm.harness.infrastructure.in.shared.SessionMode;
import dev.localllm.harness.infrastructure.out.console.ConsoleText;
import dev.localllm.harness.infrastructure.out.console.ConsoleTurnOutputAdapter;
import dev.localllm.harness.infrastructure.out.console.DiffView;
import dev.localllm.harness.infrastructure.out.console.ToolTitle;
import dev.localllm.harness.infrastructure.out.tools.EditPreview;

/**
 * Asks at the terminal whether a tool call may run. The thread of the call waits for the answer;
 * Ctrl+C cancels the whole turn, as it does while the model writes.
 */
@Component
public class CliApprovalAdapter implements ApprovalPort {

  static final int DIFF_LINES = 40;
  private static final String INDENT = "    ";
  private static final AttributedStyle QUESTION_STYLE = AttributedStyle.DEFAULT.bold();
  private static final AttributedStyle HINT_STYLE = AttributedStyle.DEFAULT.faint();
  private static final AttributedStyle WARNING_STYLE =
      AttributedStyle.DEFAULT.foreground(AttributedStyle.YELLOW);
  private static final JsonMapper JSON = JsonMapper.shared();

  private final ConsolePrompt prompt;
  private final DisplayOptions displayOptions;
  private final Terminal terminal;
  private final ConsoleTurnOutputAdapter output;
  private final AtomicReference<@Nullable PermissionMode> chosenMode = new AtomicReference<>();

  /**
   * Creates the adapter.
   *
   * @param prompt reads the answer
   * @param displayOptions tells whether a long diff is shown in full
   * @param terminal terminal to print to
   * @param output output of the turn, kept back until the user has answered
   */
  public CliApprovalAdapter(ConsolePrompt prompt, DisplayOptions displayOptions,
      Terminal terminal, ConsoleTurnOutputAdapter output) {
    this.prompt = prompt;
    this.displayOptions = displayOptions;
    this.terminal = terminal;
    this.output = output;
  }

  @Override
  public CompletableFuture<ApprovalDecision> request(ApprovalRequest request) {
    if (!prompt.interactive()) {
      return CompletableFuture.failedFuture(
          new IllegalStateException("There is no terminal to ask the user"));
    }
    return output.holdingOutput(() -> ask(request));
  }

  private CompletableFuture<ApprovalDecision> ask(ApprovalRequest request) {
    show(request);
    try {
      ApprovalDecision decision = answer(request);
      if (request.agent() == null) {
        output.onAnswer(request.call(), decision.answer() != ApprovalDecision.Answer.REJECT);
      }
      PermissionMode mode = chosenMode(request, decision);
      if (mode != null) {
        chosenMode.set(mode);
        String label = SessionMode.valueOf(mode.name()).label();
        output.changeMode(label);
        println("Режим: " + label, HINT_STYLE);
      }
      return CompletableFuture.completedFuture(decision);
    } catch (InputCancelledException e) {
      // The prompt took the signal, the turn has to get it too.
      terminal.raise(Terminal.Signal.INT);
      CompletableFuture<ApprovalDecision> cancelled = new CompletableFuture<>();
      cancelled.cancel(false);
      return cancelled;
    }
  }

  /**
   * Takes the mode the user chose when they answered a question; the session goes on in it.
   *
   * @return the mode; empty if it has not changed since the last call
   */
  public Optional<PermissionMode> takeMode() {
    return Optional.ofNullable(chosenMode.getAndSet(null));
  }

  private static @Nullable PermissionMode chosenMode(
      ApprovalRequest request, ApprovalDecision decision) {
    if (request.reason() == ApprovalReason.PLAN) {
      return decision.planMode();
    }
    return decision.answer() == ApprovalDecision.Answer.ALLOW_EDITS
        ? PermissionMode.ACCEPT_EDITS : null;
  }

  private ApprovalDecision answer(ApprovalRequest request) {
    boolean plan = request.reason() == ApprovalReason.PLAN;
    List<Choice> choices = choices(request);
    OptionalInt chosen = prompt.choose(
        choices.stream().map(Choice::label).toList(), plan ? "доработать" : "отклонить");
    if (chosen.isEmpty() && !plan) {
      return ApprovalDecision.reject("");
    }
    ApprovalDecision decision = chosen.isEmpty()
        ? ApprovalDecision.reject("") : choices.get(chosen.getAsInt()).decision();
    return decision.answer() == ApprovalDecision.Answer.REJECT
        ? ApprovalDecision.reject(prompt.ask(plan ? "  Что изменить: " : "  Почему: "))
        : decision;
  }

  private static List<Choice> choices(ApprovalRequest request) {
    if (request.reason() == ApprovalReason.PLAN) {
      return List.of(
          new Choice("Да, спрашивать о каждом изменении (manual)", ApprovalDecision.allow()),
          new Choice("Да, править файлы без вопросов (accept-edits)",
              ApprovalDecision.alwaysAllow()),
          new Choice("Доработать: написать, что изменить", ApprovalDecision.reject("")));
    }
    List<Choice> choices = new ArrayList<>();
    choices.add(new Choice("Да", ApprovalDecision.allow()));
    if (request.editsOffered()) {
      choices.add(new Choice("Да, и дальше править файлы без вопросов (accept-edits)",
          ApprovalDecision.allowEdits()));
    }
    if (request.alwaysRule() != null) {
      choices.add(new Choice("Да, всегда: " + request.alwaysRule(),
          ApprovalDecision.alwaysAllow()));
    }
    choices.add(new Choice("Нет, объяснить модели почему", ApprovalDecision.reject("")));
    return choices;
  }

  private void show(ApprovalRequest request) {
    ToolCall call = request.call();
    Optional<String> diff = EditPreview.diff(request);
    if (diff.isPresent()) {
      AgentFile newAgent = request.agentFile();
      String file = newAgent == null
          ? path(call, request.workingDirectory()) : newAgent.file().toString();
      showDiff(file, DiffView.of(diff.get()), newAgent != null || displayOptions.isVerbose());
    } else {
      // Never shortened: the user must see everything they consent to.
      arguments(call).lines()
          .forEach(line -> println(INDENT + line, AttributedStyle.DEFAULT));
    }
    println("", AttributedStyle.DEFAULT);
    println("  " + question(request), QUESTION_STYLE);
  }

  private String question(ApprovalRequest request) {
    String asker = request.agent() == null ? "" : "[" + output.labelOf(request.agent()) + "] ";
    return asker + switch (request.reason()) {
      case MODE -> action(request);
      case OUTSIDE_PROJECT -> action(request) + " Файл вне папки проекта";
      case PERMISSION_SETTINGS -> action(request) + " Это настройки разрешений проекта";
      case DANGEROUS_COMMAND -> action(request) + " Опасная команда";
      case AGENT_RUN -> "Модель выбрала агента. Запустить?";
      case AGENT_CREATE -> "Модель хочет создать агента. Записать файл?";
      case PLAN -> "Выполнить план?";
    };
  }

  private static String action(ApprovalRequest request) {
    if (PermissionRule.COMMAND_TOOL.equals(request.call().name())) {
      return "Запустить команду?";
    }
    return EditPreview.diff(request).isPresent()
        ? "Применить правку?" : "Разрешить вызов «" + ToolTitle.name(request.call().name()) + "»?";
  }

  private void showDiff(String file, DiffView diff, boolean complete) {
    print(new AttributedStringBuilder()
        .append(INDENT + ConsoleText.visible(file) + "  ")
        .append("+" + diff.added(), DiffView.ADDED_STYLE)
        .append(" ")
        .append("−" + diff.removed(), DiffView.REMOVED_STYLE)
        .toAttributedString());
    println("", AttributedStyle.DEFAULT);
    List<DiffView.Line> lines = diff.lines();
    if (lines.isEmpty()) {
      println(INDENT + "(строки не меняются)", AttributedStyle.DEFAULT);
    }
    int shown = complete ? lines.size() : Math.min(DIFF_LINES, lines.size());
    lines.subList(0, shown).forEach(line -> println("  " + line.text(), line.style()));
    if (shown < lines.size()) {
      println(INDENT + "… ещё " + (lines.size() - shown) + " строк (--verbose — полностью)",
          WARNING_STYLE);
    }
  }

  private static String path(ToolCall call, Path workingDirectory) {
    return workingDirectory.resolve(JSON.readTree(call.argumentsJson()).path("path").asString())
        .normalize().toString();
  }

  /** The command of {@code run_command}, the plan, {@code name: value} lines for other tools. */
  private static String arguments(ToolCall call) {
    try {
      JsonNode node = JSON.readTree(call.argumentsJson());
      String only = switch (call.name()) {
        case PermissionRule.COMMAND_TOOL -> "command";
        case PRESENT_PLAN_TOOL -> "plan";
        default -> "";
      };
      if (node.size() == 1 && node.path(only).isString()) {
        return node.path(only).asString();
      }
      StringBuilder text = new StringBuilder();
      node.properties().forEach(argument -> text.append(argument.getKey()).append(": ")
          .append(argument.getValue().isString()
              ? argument.getValue().asString() : argument.getValue().toString())
          .append('\n'));
      return text.isEmpty() ? call.argumentsJson() : text.toString();
    } catch (JacksonException e) {
      return call.argumentsJson();
    }
  }

  private void println(String text, AttributedStyle style) {
    print(new AttributedString(ConsoleText.visible(text), style));
  }

  private void print(AttributedString line) {
    terminal.writer().println(line.toAnsi(terminal));
    terminal.writer().flush();
  }

  /** An item of the list and what it means; a refusal still gets its comment. */
  private record Choice(String label, ApprovalDecision decision) {
  }
}
