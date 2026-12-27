package dev.localllm.harness.infrastructure.out.console;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStringBuilder;
import org.jline.utils.AttributedStyle;

import dev.localllm.harness.application.model.PermissionRule;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.port.in.ForgetModelMemoryUseCase;
import dev.localllm.harness.application.port.in.LoadSkillQuery;
import dev.localllm.harness.application.port.in.SaveModelMemoryUseCase;
import dev.localllm.harness.application.port.in.SearchKnowledgeQuery;
import dev.localllm.harness.application.port.out.ApprovalPort;
import dev.localllm.harness.infrastructure.out.tools.EditDiff;
import dev.localllm.harness.infrastructure.out.tools.KnowledgeTools;

/**
 * What a person sees of the result of a tool call; the text for the model is left out.
 *
 * @param failed whether the call or its command failed
 * @param detail stands in the line of the call
 * @param lines lines under it
 * @param diff whether they are a diff
 */
record ToolResultView(
    boolean failed, AttributedString detail, List<DiffView.Line> lines, boolean diff) {

  private static final AttributedStyle OUTPUT_STYLE = AttributedStyle.DEFAULT.faint();
  private static final AttributedStyle ERROR_STYLE =
      AttributedStyle.DEFAULT.foreground(AttributedStyle.RED);
  /** Tools whose success says nothing a person has not seen in the line of the call. */
  private static final Set<String> FOR_THE_MODEL = Set.of(ApprovalPort.PRESENT_PLAN_TOOL,
      SaveModelMemoryUseCase.TOOL_NAME, ForgetModelMemoryUseCase.TOOL_NAME);
  private static final String SUCCESS = "exit code: 0";
  private static final String STDOUT = "stdout:\n";

  /**
   * Selects what to show.
   *
   * @param result outcome of the call
   * @param asked whether the user has seen the change in a question
   * @param verbose whether all lines are shown
   */
  static ToolResultView of(ToolResult result, boolean asked, boolean verbose) {
    String output = result.output();
    if (result.error()) {
      return text(true, "", output, verbose);
    }
    if (FOR_THE_MODEL.contains(result.toolName())) {
      return text(false, "", "", verbose);
    }
    String details = verbose ? output : "";
    return switch (result.toolName()) {
      case EditDiff.TOOL_NAME -> edit(result, asked, verbose);
      case PermissionRule.COMMAND_TOOL -> command(output, verbose);
      case LoadSkillQuery.TOOL_NAME -> text(false, "", details, verbose);
      case "read_file" -> text(false, lineCount(output), details, verbose);
      case SearchKnowledgeQuery.TOOL_NAME -> text(false,
          fragments(KnowledgeTools.foundCollections(result)), details, verbose);
      default -> text(false, "", output, verbose);
    };
  }

  /** A call the user has rejected: they know why. */
  static ToolResultView rejected() {
    return text(true, "отклонено", "", false);
  }

  private static ToolResultView edit(ToolResult result, boolean asked, boolean verbose) {
    DiffView diff = DiffView.of(result.output());
    AttributedStringBuilder detail = new AttributedStringBuilder();
    // The numbers of a diff that was cut would be wrong.
    if (!result.truncated()) {
      detail.append("+" + diff.added(), DiffView.ADDED_STYLE).append(" ")
          .append("−" + diff.removed(), DiffView.REMOVED_STYLE);
    }
    return new ToolResultView(false, detail.toAttributedString(), asked ? List.of()
        : limited(diff.lines(), ToolCallFormatter.DIFF_PREVIEW_LINES, verbose), true);
  }

  private static ToolResultView command(String output, boolean verbose) {
    int end = output.indexOf('\n');
    String status = end < 0 ? output : output.substring(0, end);
    String rest = end < 0 ? "" : output.substring(end + 1);
    boolean failed = !SUCCESS.equals(status);
    return text(failed, failed ? status : "",
        rest.startsWith(STDOUT) ? rest.substring(STDOUT.length()) : rest, verbose);
  }

  private static ToolResultView text(
      boolean failed, String detail, String output, boolean verbose) {
    AttributedStyle style = failed ? ERROR_STYLE : OUTPUT_STYLE;
    List<DiffView.Line> lines = AttributedString.stripAnsi(output).stripTrailing().lines()
        .map(line -> new DiffView.Line(line, style)).toList();
    return new ToolResultView(failed, new AttributedString(detail, style),
        limited(lines, ToolCallFormatter.PREVIEW_LINES, verbose), false);
  }

  private static List<DiffView.Line> limited(
      List<DiffView.Line> lines, int limit, boolean verbose) {
    if (verbose || lines.size() <= limit) {
      return lines;
    }
    List<DiffView.Line> shown = new ArrayList<>(lines.subList(0, limit));
    shown.add(new DiffView.Line(
        "… ещё " + lines(lines.size() - limit) + " (--verbose — полностью)", OUTPUT_STYLE));
    return shown;
  }

  /** Only the lines of the file have numbers, the notes for the model have none. */
  private static String lineCount(String output) {
    return lines(output.lines().filter(line -> line.matches(" *\\d+\t.*")).count());
  }

  private static String lines(long count) {
    long tens = count % 100;
    long ones = count % 10;
    if ((tens >= 11 && tens <= 14) || ones == 0 || ones > 4) {
      return count + " строк";
    }
    return count + (ones == 1 ? " строка" : " строки");
  }

  private static String fragments(List<String> collections) {
    return collections.isEmpty() ? "ничего не найдено" : "фрагментов — " + collections.size()
        + " (" + collections.stream().distinct().collect(Collectors.joining(", ")) + ")";
  }
}
