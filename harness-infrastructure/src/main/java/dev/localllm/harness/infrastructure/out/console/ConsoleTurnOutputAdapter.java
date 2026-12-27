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
import org.jline.utils.AttributedStringBuilder;
import org.jline.utils.AttributedStyle;
import org.jline.utils.Curses;
import org.jline.utils.InfoCmp.Capability;
import org.jspecify.annotations.Nullable;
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
import dev.localllm.harness.application.port.in.ForgetModelMemoryUseCase;
import dev.localllm.harness.application.port.in.RunSubAgentUseCase;
import dev.localllm.harness.application.port.in.SaveModelMemoryUseCase;
import dev.localllm.harness.application.port.in.SearchKnowledgeQuery;
import dev.localllm.harness.application.port.out.TurnOutputPort;
import dev.localllm.harness.infrastructure.config.DisplayOptions;
import dev.localllm.harness.infrastructure.config.HarnessProperties.ThinkingDisplay;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.out.tools.JsonToolCallInspectorAdapter;
import dev.localllm.harness.infrastructure.out.tools.KnowledgeTools;

/**
 * Prints a streamed turn to the terminal.
 *
 * <p>Reasoning is shown dim with a {@code ✻} prefix ({@code stream} display) or as one summary
 * line ({@code summary} display). On a non-interactive terminal, for example {@code harness -p}
 * with redirected output, only the answer goes to stdout and the reasoning summary goes to stderr.
 * A tool call is one line with its name and main argument, {@code ●} while it runs; the result
 * turns it into {@code ✓} or {@code ✗} and adds the first lines of the output, all of them with
 * {@code --verbose}. The diff of an edit is shown up to 40 lines unless the user has seen it in a
 * question. On a non-interactive terminal calls go to stderr as {@code ⏺ name(arguments)} with
 * the first lines of the result. Between {@link #startTurn} and {@link #endTurn} the bottom rows
 * tell what goes on. The work of an agent the model called is printed
 * in whole lines after its name,
 * {@code [name#2]} for the second call of the same agent in one answer and {@code [name>other]}
 * for an agent it called.
 */
@Component
public final class ConsoleTurnOutputAdapter implements TurnOutputPort {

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
  private static final String THINKING = "Думаю…";
  private static final String WORKING = "Работаю…";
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
  private final LiveRows rows;
  private final JsonToolCallInspectorAdapter inspector = new JsonToolCallInspectorAdapter();
  private final AgentLabels agents = new AgentLabels();

  private Phase phase = Phase.IDLE;
  private long thinkingStartedAt;
  private int thinkingChars;
  private boolean atLineStart = true;
  private final Map<String, ToolCall> calls = new HashMap<>();
  /** Whether the user allowed the calls they were asked about, by the id of the call. */
  private final Map<String, Boolean> answers = new HashMap<>();
  private @Nullable RunningLine running;
  /** The memory call whose note says all there is to say. */
  private @Nullable String notedCall;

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
    this.rows = new LiveRows(terminal, this);
  }

  /**
   * Shows what goes on and the status line at the bottom until {@link #endTurn()}; a
   * non-interactive terminal shows nothing.
   *
   * @param line the status line
   */
  public synchronized void startTurn(StatusLine line) {
    if (isInteractive()) {
      rows.activity(THINKING);
      rows.start(line);
    }
  }

  /** Removes the bottom rows, also after a turn that failed in the middle of a line. */
  public synchronized void endTurn() {
    if (isInteractive()) {
      rows.stop();
      endLine();
      forgetTurn();
      writer().flush();
    }
  }

  /**
   * Shows the mode the user has chosen during the turn.
   *
   * @param mode label of the mode
   */
  public synchronized void changeMode(String mode) {
    rows.change(line -> line.withMode(mode));
  }

  private void forgetTurn() {
    phase = Phase.IDLE;
    calls.clear();
    answers.clear();
    running = null;
    notedCall = null;
  }

  @Override
  public synchronized void onThinking(String text) {
    rows.activity(THINKING);
    if (phase == Phase.IDLE || phase == Phase.CALLING) {
      separateFromCalls();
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
    rows.activity(null);
    if (phase == Phase.THINKING) {
      finishThinking();
    }
    separateFromCalls();
    phase = Phase.ANSWERING;
    print(text);
  }

  @Override
  public synchronized void onToolCall(ToolCall call) {
    rows.activity(WORKING);
    if (phase == Phase.THINKING) {
      finishThinking();
    }
    nameAgent(call, "");
    if (isInteractive()) {
      endLine();
      if (phase == Phase.ANSWERING) {
        println("");
      }
      calls.put(call.id(), call);
      println(callLine("● ", ConsoleText.MARK_STYLE, call, AttributedString.EMPTY));
      writer().flush();
      running = new RunningLine(call.id(), holdable.changes(), terminal.getWidth());
    } else {
      diagnostics.println(TOOL_PREFIX + formatter.call(call));
      diagnostics.flush();
    }
    phase = Phase.CALLING;
  }

  /**
   * Remembers the answer to a question about a call of the chat: what the user has seen in it is
   * not printed again with the result.
   *
   * @param call the call
   * @param allowed whether it may run
   */
  public synchronized void onAnswer(ToolCall call, boolean allowed) {
    answers.put(call.id(), allowed);
  }

  @Override
  public synchronized Optional<TurnOutputPort> subAgent(SubAgentCall agent) {
    return Optional.of(new ConsoleAgentOutput(this, agentLines, labelOf(agent)));
  }

  /** Names the agents in the order of their calls, which start in any order. */
  synchronized void nameAgent(ToolCall call, String caller) {
    if (RunSubAgentUseCase.TOOL_NAME.equals(call.name())) {
      inspector.agentTask(call).ifPresent(task -> agents.add(call.id(), caller, task.agent()));
    }
  }

  /**
   * Tells how the lines of an agent are marked.
   *
   * @param agent call of the agent
   * @return its name after those of its callers, with a number if one answer called it more than
   *     once
   */
  public synchronized String labelOf(SubAgentCall agent) {
    return agents.of(agent, "");
  }

  /**
   * Asks the user something while the output of everything else is kept back.
   *
   * @param question writes to the terminal itself and reads the answer
   * @param <T> type of the answer
   * @return the answer
   */
  public <T> T holdingOutput(Supplier<T> question) {
    synchronized (this) {
      rows.hide();
      holdable.hold();
    }
    try {
      return question.get();
    } finally {
      synchronized (this) {
        holdable.release();
        rows.show();
      }
    }
  }

  /** Tells whose result comes if the answer called several agents; empty otherwise. */
  synchronized String endAgent(String callId) {
    String agent = agents.remove(callId);
    if (agent == null) {
      return "";
    }
    // An agent that failed has not ended its last line.
    agentLines.end(agent);
    return agents.callsOfTheChat() > 1 ? "[" + agent + "] " : "";
  }

  @Override
  public synchronized void onToolResult(ToolResult result) {
    String agent = endAgent(result.callId());
    if (isInteractive()) {
      showResult(result, agent);
      rows.activity(calls.isEmpty() ? THINKING : WORKING);
    } else {
      logResult(result, agent);
    }
  }

  private void showResult(ToolResult result, String agent) {
    ToolCall call = calls.remove(result.callId());
    Boolean allowed = answers.remove(result.callId());
    boolean noted = result.callId().equals(notedCall);
    notedCall = null;
    if (noted && !result.error()) {
      return;
    }
    ToolResultView view = Boolean.FALSE.equals(allowed) ? ToolResultView.rejected()
        : ToolResultView.of(result, allowed != null, displayOptions.isVerbose());
    endLine();
    eraseRunning(result.callId());
    println(callLine(view.failed() ? "✗ " : "✓ ", view.failed() ? ERROR_STYLE : TOOL_STYLE,
        call == null ? new ToolCall(result.callId(), result.toolName(), "{}") : call,
        view.detail()));
    printLines(result, view, agent);
    writer().flush();
    phase = Phase.CALLING;
  }

  private void printLines(ToolResult result, ToolResultView view, String agent) {
    boolean verbose = displayOptions.isVerbose();
    List<DiffView.Line> lines = new ArrayList<>(view.lines());
    if (verbose) {
      lines.add(new DiffView.Line(duration(result), AttributedStyle.DEFAULT.faint()));
    }
    for (int i = 0; i < lines.size(); i++) {
      DiffView.Line line = lines.get(i);
      String prefix = view.diff() ? "  " : resultPrefix(i) + (i == 0 ? agent : "");
      AttributedString text = new AttributedStringBuilder().append(prefix)
          .append(ConsoleText.visible(line.text()), line.style()).toAttributedString();
      println((verbose ? text : ConsoleText.fit(text, columns())).toAnsi(terminal));
    }
  }

  private void logResult(ToolResult result, String agent) {
    boolean verbose = displayOptions.isVerbose();
    if (SearchKnowledgeQuery.TOOL_NAME.equals(result.toolName()) && !result.error()) {
      printNote(knowledgeSummary(KnowledgeTools.foundCollections(result)));
      if (!verbose) {
        return;
      }
    }
    List<String> lines = new ArrayList<>(formatter.outputLines(result, verbose));
    lines.set(0, agent + lines.getFirst());
    if (verbose) {
      lines.add(duration(result));
    }
    for (int i = 0; i < lines.size(); i++) {
      diagnostics.println(resultPrefix(i) + lines.get(i));
    }
    diagnostics.flush();
  }

  private static String duration(ToolResult result) {
    return String.format(Locale.ROOT, "%.1f с%s", result.duration().toMillis() / 1000.0,
        result.truncated() ? " · вывод обрезан" : "");
  }

  /** The line of a call; a long argument is cut so that the detail stays visible. */
  private String callLine(
      String mark, AttributedStyle style, ToolCall call, AttributedString detail) {
    AttributedStringBuilder end = new AttributedStringBuilder();
    if (!detail.isEmpty()) {
      end.append("  ").append(detail);
    }
    AttributedString start = new AttributedStringBuilder().append(mark, style)
        .append(ToolTitle.of(call)).toAttributedString();
    return new AttributedStringBuilder()
        .append(ConsoleText.fit(start, columns() - end.columnLength())).append(end)
        .toAttributedString().toAnsi(terminal);
  }

  /** The last column stays free: some terminals wrap as soon as it is filled. */
  private int columns() {
    return ConsoleText.width(terminal) - 1;
  }

  /** Erases the line of a running call unless something was printed after it. */
  private void eraseRunning(String callId) {
    RunningLine line = running;
    if (line == null || !line.callId().equals(callId)) {
      return;
    }
    running = null;
    // A window of another width may have wrapped the line.
    if (line.changes() == holdable.changes() && line.width() == terminal.getWidth()) {
      // Through the writer: it may be kept back by a question.
      Curses.tputs(writer(), terminal.getStringCapability(Capability.cursor_up));
      Curses.tputs(writer(), terminal.getStringCapability(Capability.clr_eol));
    }
  }

  private void separateFromCalls() {
    if (phase == Phase.CALLING && isInteractive()) {
      endLine();
      println("");
    }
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
    forgetTurn();
    rows.activity(null);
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
    ANSWERING,
    CALLING
  }

  /** The line of the last call and how the terminal was right after it. */
  private record RunningLine(String callId, long changes, int width) {
  }

  /**
   * Prints the change like {@code /remember} and {@code /forget} do; the note takes the place of
   * the line of the tool call.
   */
  @Override
  public synchronized void onMemoryChanged(MemoryChangeResult change) {
    MemoryEntryResult entry = change.entry();
    String scope = entry.scope() == MemoryScope.GLOBAL ? "общая" : "проекта";
    String message = (change.action() == MemoryChangeAction.SAVED
        ? "Запомнено (" + scope + "): " : "Забыто: ")
        + entry.shortId() + "  " + entry.text().replace("\n", " ");
    ToolCall call = running == null ? null : calls.get(running.callId());
    if (call != null && (SaveModelMemoryUseCase.TOOL_NAME.equals(call.name())
        || ForgetModelMemoryUseCase.TOOL_NAME.equals(call.name()))) {
      eraseRunning(call.id());
      notedCall = call.id();
    }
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
