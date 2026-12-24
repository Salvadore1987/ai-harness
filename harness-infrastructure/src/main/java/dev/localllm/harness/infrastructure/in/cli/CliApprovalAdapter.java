package dev.localllm.harness.infrastructure.in.cli;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import org.jline.terminal.Terminal;
import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStyle;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.ApprovalDecision;
import dev.localllm.harness.application.model.ApprovalReason;
import dev.localllm.harness.application.model.ApprovalRequest;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.PermissionRule;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.port.out.ApprovalPort;
import dev.localllm.harness.infrastructure.config.DisplayOptions;
import dev.localllm.harness.infrastructure.out.console.ConsoleTurnOutputAdapter;
import dev.localllm.harness.infrastructure.out.tools.EditPreview;

/**
 * Asks at the terminal whether a tool call may run. The thread of the call waits for the answer;
 * Ctrl+C cancels the whole turn, as it does while the model writes.
 */
@Component
public class CliApprovalAdapter implements ApprovalPort {

  static final int DIFF_LINES = 40;
  private static final int ATTEMPTS = 3;
  private static final String INDENT = "    ";
  private static final String QUESTION = "Ответ: ";
  private static final AttributedStyle TITLE_STYLE =
      AttributedStyle.DEFAULT.foreground(AttributedStyle.YELLOW);
  private static final JsonMapper JSON = JsonMapper.shared();

  private final ConsolePrompt prompt;
  private final DisplayOptions displayOptions;
  private final Terminal terminal;
  private final ConsoleTurnOutputAdapter output;
  private final AtomicReference<@Nullable PermissionMode> planMode = new AtomicReference<>();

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
      if (request.reason() == ApprovalReason.PLAN) {
        planMode.set(decision.planMode());
      }
      return CompletableFuture.completedFuture(decision);
    } catch (InputCancelledException e) {
      // The line reader took the signal, the turn has to get it too.
      terminal.raise(Terminal.Signal.INT);
      CompletableFuture<ApprovalDecision> cancelled = new CompletableFuture<>();
      cancelled.cancel(false);
      return cancelled;
    }
  }

  /**
   * Takes the mode the user chose when they approved a plan; the session goes on in it.
   *
   * @return the mode; empty if no plan was approved since the last call
   */
  public Optional<PermissionMode> takePlanMode() {
    return Optional.ofNullable(planMode.getAndSet(null));
  }

  private ApprovalDecision answer(ApprovalRequest request) {
    boolean lasting = request.alwaysRule() != null || request.reason() == ApprovalReason.PLAN;
    // The end of the input looks like an empty answer, so the attempts are limited.
    for (int i = 0; i < ATTEMPTS; i++) {
      String[] answer = prompt.ask(QUESTION).strip().split("\\s+", 2);
      String comment = answer.length > 1 ? answer[1] : "";
      if ("3".equals(answer[0])) {
        return ApprovalDecision.reject(comment);
      }
      if (comment.isEmpty() && "1".equals(answer[0])) {
        return ApprovalDecision.allow();
      }
      if (comment.isEmpty() && "2".equals(answer[0]) && lasting) {
        return ApprovalDecision.alwaysAllow();
      }
      println(choices(request), AttributedStyle.DEFAULT);
    }
    return ApprovalDecision.reject("");
  }

  private void show(ApprovalRequest request) {
    ToolCall call = request.call();
    println(title(request), TITLE_STYLE);
    Optional<String> diff = EditPreview.diff(request);
    if (diff.isPresent()) {
      boolean newAgent = request.agentFile() != null;
      if (!newAgent) {
        println(INDENT + path(call, request.workingDirectory()), AttributedStyle.DEFAULT);
      }
      showDiff(diff.get(), newAgent || displayOptions.isVerbose());
    } else {
      // Never shortened: the user must see everything they consent to.
      arguments(call).lines()
          .forEach(line -> println(INDENT + line, AttributedStyle.DEFAULT));
    }
    println(choices(request), AttributedStyle.DEFAULT);
  }

  private String title(ApprovalRequest request) {
    String allow = asker(request) + "Разрешить " + request.call().name() + "?";
    return switch (request.reason()) {
      case MODE -> allow;
      case OUTSIDE_PROJECT -> allow + " Файл вне папки проекта";
      case PERMISSION_SETTINGS -> allow + " Это настройки разрешений проекта";
      case DANGEROUS_COMMAND -> allow + " Опасная команда";
      case AGENT_RUN -> asker(request) + "Модель выбрала агента. Запустить?";
      case AGENT_CREATE -> asker(request) + "Модель хочет создать агента. Записать файл?";
      case PLAN -> asker(request) + "Выполнить план?";
    };
  }

  private String asker(ApprovalRequest request) {
    return request.agent() == null ? "? " : "? [" + output.labelOf(request.agent()) + "] ";
  }

  private void showDiff(String diff, boolean complete) {
    List<String> lines = diff.lines().toList();
    if (lines.isEmpty()) {
      println(INDENT + "(строки не меняются)", AttributedStyle.DEFAULT);
    }
    int shown = complete ? lines.size() : Math.min(DIFF_LINES, lines.size());
    lines.subList(0, shown).forEach(
        line -> println(INDENT + line, ConsoleTurnOutputAdapter.diffStyle(line)));
    if (shown < lines.size()) {
      println(INDENT + "… ещё " + (lines.size() - shown) + " строк (--verbose — полностью)",
          TITLE_STYLE);
    }
  }

  private static String choices(ApprovalRequest request) {
    if (request.reason() == ApprovalReason.PLAN) {
      return "  1 — выполнять, спрашивать о каждом изменении (manual)"
          + " · 2 — выполнять, правки без вопросов (accept-edits)"
          + " · 3 [что изменить] — доработать";
    }
    PermissionRule alwaysRule = request.alwaysRule();
    return "  1 — разрешить"
        + (alwaysRule == null ? "" : " · 2 — разрешать всегда: " + alwaysRule)
        + " · 3 [причина] — отклонить";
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
    // The text comes from the model: an escape sequence or a carriage return could hide a part.
    String visible = text.replace("\t", "  ").replaceAll("[\\p{Cc}\\p{Cf}]", "�");
    terminal.writer().println(new AttributedString(visible, style).toAnsi(terminal));
    terminal.writer().flush();
  }
}
