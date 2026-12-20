package dev.localllm.harness.infrastructure.in.cli;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import org.jline.terminal.Terminal;
import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStyle;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.ApprovalDecision;
import dev.localllm.harness.application.model.ApprovalRequest;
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

  /**
   * Creates the adapter.
   *
   * @param prompt reads the answer
   * @param displayOptions tells whether a long diff is shown in full
   * @param terminal terminal to print to
   */
  public CliApprovalAdapter(ConsolePrompt prompt, DisplayOptions displayOptions,
      Terminal terminal) {
    this.prompt = prompt;
    this.displayOptions = displayOptions;
    this.terminal = terminal;
  }

  @Override
  public CompletableFuture<ApprovalDecision> request(ApprovalRequest request) {
    if (!prompt.interactive()) {
      return CompletableFuture.failedFuture(
          new IllegalStateException("There is no terminal to ask the user"));
    }
    show(request);
    try {
      return CompletableFuture.completedFuture(answer(request.alwaysRule()));
    } catch (InputCancelledException e) {
      // The line reader took the signal, the turn has to get it too.
      terminal.raise(Terminal.Signal.INT);
      CompletableFuture<ApprovalDecision> cancelled = new CompletableFuture<>();
      cancelled.cancel(false);
      return cancelled;
    }
  }

  private ApprovalDecision answer(@Nullable PermissionRule alwaysRule) {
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
      if (comment.isEmpty() && "2".equals(answer[0]) && alwaysRule != null) {
        return ApprovalDecision.alwaysAllow();
      }
      println(choices(alwaysRule), AttributedStyle.DEFAULT);
    }
    return ApprovalDecision.reject("");
  }

  private void show(ApprovalRequest request) {
    ToolCall call = request.call();
    println("? Разрешить " + call.name() + "?" + switch (request.reason()) {
      case MODE -> "";
      case OUTSIDE_PROJECT -> " Файл вне папки проекта";
      case PERMISSION_SETTINGS -> " Это настройки разрешений проекта";
      case DANGEROUS_COMMAND -> " Опасная команда";
    }, TITLE_STYLE);
    Optional<String> diff = EditPreview.diff(call, request.workingDirectory());
    if (diff.isPresent()) {
      println(INDENT + path(call, request.workingDirectory()), AttributedStyle.DEFAULT);
      showDiff(diff.get());
    } else {
      // Never shortened: the user must see everything they consent to.
      arguments(call).lines()
          .forEach(line -> println(INDENT + line, AttributedStyle.DEFAULT));
    }
    println(choices(request.alwaysRule()), AttributedStyle.DEFAULT);
  }

  private void showDiff(String diff) {
    List<String> lines = diff.lines().toList();
    if (lines.isEmpty()) {
      println(INDENT + "(строки не меняются)", AttributedStyle.DEFAULT);
    }
    int shown = displayOptions.isVerbose() ? lines.size() : Math.min(DIFF_LINES, lines.size());
    lines.subList(0, shown).forEach(
        line -> println(INDENT + line, ConsoleTurnOutputAdapter.diffStyle(line)));
    if (shown < lines.size()) {
      println(INDENT + "… ещё " + (lines.size() - shown) + " строк (--verbose — полностью)",
          TITLE_STYLE);
    }
  }

  private static String choices(@Nullable PermissionRule alwaysRule) {
    return "  1 — разрешить"
        + (alwaysRule == null ? "" : " · 2 — разрешать всегда: " + alwaysRule)
        + " · 3 [причина] — отклонить";
  }

  private static String path(ToolCall call, Path workingDirectory) {
    return workingDirectory.resolve(JSON.readTree(call.argumentsJson()).path("path").asString())
        .normalize().toString();
  }

  /** The command of {@code run_command}, {@code name: value} lines for other tools. */
  private static String arguments(ToolCall call) {
    try {
      JsonNode node = JSON.readTree(call.argumentsJson());
      if (PermissionRule.COMMAND_TOOL.equals(call.name()) && node.size() == 1
          && node.path("command").isString()) {
        return node.path("command").asString();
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
