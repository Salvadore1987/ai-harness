package dev.localllm.harness.infrastructure.out.console;

import java.io.PrintStream;
import java.io.PrintWriter;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.jline.terminal.Terminal;
import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStyle;
import org.jline.utils.InfoCmp.Capability;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.KnowledgeProgressResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.MemoryChangeAction;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.port.in.RunSubAgentUseCase;
import dev.localllm.harness.application.port.in.SearchKnowledgeQuery;
import dev.localllm.harness.application.port.out.TurnOutputPort;
import dev.localllm.harness.infrastructure.config.DisplayOptions;
import dev.localllm.harness.infrastructure.config.HarnessProperties.ThinkingDisplay;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.out.tools.EditDiff;
import dev.localllm.harness.infrastructure.out.tools.JsonToolCallInspectorAdapter;
import dev.localllm.harness.infrastructure.out.tools.KnowledgeTools;

/**
 * Prints a streamed turn to the terminal.
 *
 * <p>Reasoning is shown dim with a {@code ✻} prefix ({@code stream} display) or as one summary
 * line ({@code summary} display). On a non-interactive terminal, for example {@code harness -p}
 * with redirected output, only the answer goes to stdout and the reasoning summary goes to stderr.
 * Tool calls are shown as {@code ⏺ name(arguments)} followed by the first lines of the result,
 * or the whole result with {@code --verbose}; on a non-interactive terminal they go to stderr.
 * The diff of {@code edit_file} is shown in full up to 40 lines, added lines green and removed
 * lines red. The work of an agent the model called is printed in whole lines after its name,
 * {@code [name#2]} for the second call of the same agent in one answer.
 */
@Component
public class ConsoleTurnOutputAdapter implements TurnOutputPort {

  private static final double CHARS_PER_TOKEN = 3.5;
  private static final String THINKING_PREFIX = "✻ ";
  private static final String NOTE_PREFIX = "◆ ";
  private static final AttributedStyle THINKING_STYLE = AttributedStyle.DEFAULT.italic();
  private static final AttributedStyle WARNING_STYLE =
      AttributedStyle.DEFAULT.foreground(AttributedStyle.YELLOW);
  private static final AttributedStyle ERROR_STYLE =
      AttributedStyle.DEFAULT.foreground(AttributedStyle.RED);
  private static final AttributedStyle TOOL_STYLE =
      AttributedStyle.DEFAULT.foreground(AttributedStyle.GREEN);
  private static final AttributedStyle TOOL_OUTPUT_STYLE = AttributedStyle.DEFAULT.faint();
  private static final AttributedStyle ADDED_STYLE =
      AttributedStyle.DEFAULT.foreground(AttributedStyle.GREEN);
  private static final AttributedStyle REMOVED_STYLE =
      AttributedStyle.DEFAULT.foreground(AttributedStyle.RED);
  private static final AttributedStyle HUNK_STYLE =
      AttributedStyle.DEFAULT.foreground(AttributedStyle.CYAN);
  private static final String TOOL_PREFIX = "⏺ ";
  private static final String RESULT_PREFIX = "  ⎿ ";
  private static final String RESULT_INDENT = "    ";

  private final Terminal terminal;
  private final HoldableWriter holdable;
  private final PrintWriter writer;
  private final ThinkingDisplay display;
  private final PrintStream diagnostics;
  private final DisplayOptions displayOptions;
  private final ToolCallFormatter formatter = new ToolCallFormatter();
  private final LabelledLines agentLines;
  private final JsonToolCallInspectorAdapter inspector = new JsonToolCallInspectorAdapter();
  /** Labels of the called agents by the id of the call, until the result comes. */
  private final Map<String, String> agents = new HashMap<>();
  private final Map<String, Integer> agentCalls = new HashMap<>();

  private Phase phase = Phase.IDLE;
  private long thinkingStartedAt;
  private int thinkingChars;
  private boolean atLineStart = true;

  /**
   * Creates the adapter.
   *
   * @param terminal terminal to print to
   * @param properties harness settings with the thinking display mode
   * @param displayOptions command line display flags
   */
  @Autowired
  public ConsoleTurnOutputAdapter(
      Terminal terminal, HarnessProperties properties, DisplayOptions displayOptions) {
    this(terminal, properties.thinking().display(), System.err, displayOptions);
  }

  ConsoleTurnOutputAdapter(Terminal terminal, ThinkingDisplay display, PrintStream diagnostics,
      DisplayOptions displayOptions) {
    this.terminal = terminal;
    this.display = display;
    this.diagnostics = diagnostics;
    this.displayOptions = displayOptions;
    this.holdable = new HoldableWriter(terminal.writer());
    this.writer = new PrintWriter(holdable);
    this.agentLines = new LabelledLines(terminal, writer, diagnostics);
  }

  @Override
  public synchronized void onThinking(String text) {
    if (phase == Phase.IDLE) {
      phase = Phase.THINKING;
      thinkingStartedAt = System.nanoTime();
      thinkingChars = 0;
      if (isStreamingThinking()) {
        print(styled(THINKING_PREFIX, THINKING_STYLE));
      }
    }
    thinkingChars += text.length();
    if (isStreamingThinking()) {
      print(styled(text, THINKING_STYLE));
    }
  }

  @Override
  public synchronized void onContent(String text) {
    if (phase == Phase.THINKING) {
      finishThinking();
    }
    phase = Phase.ANSWERING;
    print(text);
  }

  @Override
  public synchronized void onToolCall(ToolCall call) {
    if (phase == Phase.THINKING) {
      finishThinking();
    }
    if (RunSubAgentUseCase.TOOL_NAME.equals(call.name())) {
      inspector.agentTask(call).ifPresent(task -> label(call.id(), task.agent()));
    }
    String formatted = formatter.call(call);
    if (isInteractive()) {
      endLine();
      if (phase == Phase.ANSWERING) {
        println("");
      }
      println(styled(TOOL_PREFIX, TOOL_STYLE) + formatted);
      writer().flush();
    } else {
      diagnostics.println(TOOL_PREFIX + formatted);
      diagnostics.flush();
    }
    phase = Phase.IDLE;
  }

  @Override
  public synchronized Optional<TurnOutputPort> subAgent(SubAgentCall agent) {
    agents.putIfAbsent(agent.id(), agent.agent());
    return Optional.of(new ConsoleAgentOutput(this, agentLines, labelOf(agent)));
  }

  /**
   * Tells how the lines of an agent are marked.
   *
   * @param agent call of the agent
   * @return its name, with a number if one answer called it more than once
   */
  public synchronized String labelOf(SubAgentCall agent) {
    return agents.getOrDefault(agent.id(), agent.agent());
  }

  /**
   * Asks the user something while the output of everything else is kept back.
   *
   * @param question writes to the terminal itself and reads the answer
   * @param <T> type of the answer
   * @return the answer
   */
  public <T> T holdingOutput(Supplier<T> question) {
    holdable.hold();
    try {
      return question.get();
    } finally {
      holdable.release();
    }
  }

  private void label(String callId, String agent) {
    if (agents.isEmpty()) {
      agentCalls.clear();
    }
    int number = agentCalls.merge(agent, 1, Integer::sum);
    agents.put(callId, number == 1 ? agent : agent + "#" + number);
  }

  /** Tells whose result comes if the answer called several agents; empty otherwise. */
  private String endAgent(String callId) {
    String agent = agents.remove(callId);
    if (agent == null) {
      return "";
    }
    // An agent that failed has not ended its last line.
    agentLines.end(agent);
    int calls = agentCalls.values().stream().mapToInt(Integer::intValue).sum();
    return calls > 1 ? "[" + agent + "] " : "";
  }

  @Override
  public synchronized void onToolResult(ToolResult result) {
    String agent = endAgent(result.callId());
    boolean verbose = displayOptions.isVerbose();
    boolean isKnowledge =
        SearchKnowledgeQuery.TOOL_NAME.equals(result.toolName()) && !result.error();
    if (isKnowledge) {
      printNote(knowledgeSummary(KnowledgeTools.foundCollections(result)));
    }
    if (isKnowledge && !verbose) {
      endResult();
      return;
    }
    List<String> lines = new ArrayList<>(formatter.outputLines(result, verbose));
    lines.set(0, agent + lines.getFirst());
    if (verbose) {
      lines.add(String.format(Locale.ROOT, "%.1f с%s", result.duration().toMillis() / 1000.0,
          result.truncated() ? " · вывод обрезан" : ""));
    }
    if (isInteractive()) {
      printStyledResult(result, lines);
    } else {
      for (int i = 0; i < lines.size(); i++) {
        diagnostics.println(resultPrefix(i) + lines.get(i));
      }
      diagnostics.flush();
    }
  }

  private void endResult() {
    if (isInteractive()) {
      println("");
      writer().flush();
    }
  }

  private void printStyledResult(ToolResult result, List<String> lines) {
    AttributedStyle style = result.error() ? ERROR_STYLE : TOOL_OUTPUT_STYLE;
    boolean diff = EditDiff.isDiff(result);
    for (int i = 0; i < lines.size(); i++) {
      String line = lines.get(i);
      println(resultPrefix(i) + styled(line, diff && i > 0 ? diffStyle(line) : style));
    }
    endResult();
  }

  private static String resultPrefix(int index) {
    return index == 0 ? RESULT_PREFIX : RESULT_INDENT;
  }

  @Override
  public synchronized void onComplete(TurnResult result) {
    if (phase == Phase.THINKING) {
      finishThinking();
    }
    endLine();
    switch (result.status()) {
      case CANCELLED -> println(styled("⏹ генерация остановлена", WARNING_STYLE));
      case INTERRUPTED -> println(styled("⚠ ответ прерван: соединение с Ollama оборвалось",
          ERROR_STYLE));
      case COMPLETED -> {
        // the answer itself is the whole output
      }
    }
    phase = Phase.IDLE;
    writer().flush();
  }

  @Override
  public synchronized void onCompaction(CompactionResult result) {
    String message;
    if (!result.compacted()) {
      message = "⚠ контекст почти заполнен, но сжимать нечего: последние сообщения слишком длинные";
    } else if (result.summarized()) {
      message = String.format(Locale.ROOT, "↻ история сжата: ~%d → ~%d токенов",
          result.tokensBefore(), result.tokensAfter());
    } else {
      message = String.format(Locale.ROOT,
          "↻ старые сообщения отброшены без сводки: ~%d → ~%d токенов",
          result.tokensBefore(), result.tokensAfter());
    }
    endLine();
    println(styled(message, result.compacted() ? THINKING_STYLE : WARNING_STYLE));
    writer().flush();
  }

  /**
   * Style of a line of a unified diff.
   *
   * @param line the line with its marker
   * @return green for added, red for removed lines
   */
  public static AttributedStyle diffStyle(String line) {
    if (line.startsWith("+")) {
      return ADDED_STYLE;
    }
    if (line.startsWith("-")) {
      return REMOVED_STYLE;
    }
    return line.startsWith("@@") ? HUNK_STYLE : TOOL_OUTPUT_STYLE;
  }

  private void finishThinking() {
    if (isStreamingThinking()) {
      endLine();
      println("");
      return;
    }
    String summary = thinkingSummary();
    if (isInteractive()) {
      println(styled(summary, THINKING_STYLE));
    } else {
      diagnostics.println(summary);
      diagnostics.flush();
    }
  }

  private String thinkingSummary() {
    Duration elapsed = Duration.ofNanos(System.nanoTime() - thinkingStartedAt);
    long tokens = Math.round(thinkingChars / CHARS_PER_TOKEN);
    return String.format(Locale.ROOT, "%sразмышлял %.1f с (~%d токенов)",
        THINKING_PREFIX, elapsed.toMillis() / 1000.0, tokens);
  }

  private boolean isStreamingThinking() {
    return display == ThinkingDisplay.STREAM && isInteractive();
  }

  private boolean isInteractive() {
    String type = terminal.getType();
    return !Terminal.TYPE_DUMB.equals(type) && !Terminal.TYPE_DUMB_COLOR.equals(type);
  }

  private String styled(String text, AttributedStyle style) {
    return new AttributedString(text, style).toAnsi(terminal);
  }

  private void print(String text) {
    if (text.isEmpty()) {
      return;
    }
    writer().print(text);
    writer().flush();
    atLineStart = text.endsWith("\n");
  }

  private void println(String text) {
    writer().println(text);
    atLineStart = true;
  }

  private void endLine() {
    if (!atLineStart) {
      println("");
    }
  }

  private PrintWriter writer() {
    return writer;
  }

  private enum Phase {
    IDLE,
    THINKING,
    ANSWERING
  }

  /**
   * Prints the change between the tool call and its result, like {@code /remember} and
   * {@code /forget} do.
   */
  @Override
  public synchronized void onMemoryChanged(MemoryChangeResult change) {
    MemoryEntryResult entry = change.entry();
    String scope = entry.scope() == MemoryScope.GLOBAL ? "общая" : "проекта";
    String message = (change.action() == MemoryChangeAction.SAVED
        ? "Запомнено (" + scope + "): " : "Забыто: ")
        + entry.shortId() + "  " + entry.text().replace("\n", " ");
    printNote(message);
  }

  @Override
  public synchronized void onWarning(String message) {
    printLine("⚠ " + message, WARNING_STYLE);
  }

  /**
   * Redraws the status line of the indexing and leaves the cursor at its start, so the next
   * output replaces it. Redirected output gets no progress.
   */
  @Override
  public synchronized void onKnowledgeProgress(KnowledgeProgressResult progress) {
    if (!isInteractive()) {
      return;
    }
    if (progress.done() < progress.total()) {
      writer().print(styled(String.format(Locale.ROOT, "↻ %s: %d из %d документов",
          progress.collection(), progress.done(), progress.total()), THINKING_STYLE));
    }
    terminal.puts(Capability.clr_eol);
    writer().print('\r');
    writer().flush();
  }

  private static String knowledgeSummary(List<String> collections) {
    return collections.isEmpty() ? "База знаний: ничего не найдено"
        : "База знаний: фрагментов — " + collections.size() + " ("
            + collections.stream().distinct().collect(Collectors.joining(", ")) + ")";
  }

  private void printNote(String message) {
    printLine(NOTE_PREFIX + message, TOOL_STYLE);
  }

  private void printLine(String line, AttributedStyle style) {
    if (isInteractive()) {
      endLine();
      println(styled(line, style));
      writer().flush();
    } else {
      diagnostics.println(line);
      diagnostics.flush();
    }
  }
}
