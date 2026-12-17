package dev.localllm.harness.infrastructure.out.mcp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeoutException;

import org.jline.terminal.Terminal;
import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStyle;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Collects problems of the MCP startup and prints them as warnings.
 *
 * <p>Servers connect on background threads while the REPL owns the terminal, so problems are
 * queued and printed by {@link #flush()} on the thread that waits for the MCP tools. Everything
 * is also written to the log.
 *
 * <p>A client other than the terminal, such as the desktop adapter, attaches a
 * {@link McpStatusListener}: it gets the states and problems recorded so far, then every new
 * event, and the terminal gets nothing more.
 */
@Component
public class McpStartupReporter {

  private static final Logger log = LoggerFactory.getLogger(McpStartupReporter.class);
  private static final AttributedStyle WARNING_STYLE =
      AttributedStyle.DEFAULT.foreground(AttributedStyle.YELLOW);

  private final Terminal terminal;
  /** Terminal warnings: failed servers and configuration problems, in the order they came. */
  private final Queue<String> warnings = new ConcurrentLinkedQueue<>();
  /** Configuration problems not yet delivered to a listener. */
  private final List<String> problems = new ArrayList<>();
  private final Map<String, McpServerStatus> statuses = new LinkedHashMap<>();
  private @Nullable McpStatusListener listener;

  /**
   * Creates the reporter.
   *
   * @param terminal terminal receiving the warnings
   */
  public McpStartupReporter(Terminal terminal) {
    this.terminal = terminal;
  }

  /**
   * Records a server whose connection has started.
   *
   * @param server server name
   */
  public void connecting(String server) {
    log.info("MCP server {} connecting", server);
    publish(new McpServerStatus(server, McpServerState.CONNECTING, null, null), null);
  }

  /**
   * Records a server that connected.
   *
   * @param server server name
   * @param tools number of its tools
   */
  public void connected(String server, int tools) {
    log.info("MCP server {} connected with {} tools", server, tools);
    publish(new McpServerStatus(server, McpServerState.CONNECTED, tools, null), null);
  }

  /**
   * Records a server that could not be connected; its tools stay unavailable.
   *
   * @param server server name
   * @param error the failure
   */
  public void failed(String server, Throwable error) {
    log.warn("MCP server {} is unavailable", server, error);
    String reason = hasCause(error, TimeoutException.class)
        ? "нет ответа на инициализацию" : describe(error);
    String warning = "MCP-сервер «" + server + "» недоступен: " + reason;
    publish(new McpServerStatus(server, McpServerState.FAILED, null, reason), warning);
  }

  /**
   * Records a configuration problem that does not stop the other servers.
   *
   * @param message what is wrong, in the user's language
   */
  public void problem(String message) {
    log.warn("MCP configuration problem: {}", message);
    McpStatusListener current;
    synchronized (this) {
      current = listener;
      if (current == null) {
        warnings.add(message);
        problems.add(message);
        return;
      }
    }
    current.onProblem(message);
  }

  /**
   * Sends the startup events to a listener instead of the terminal: first the states and the
   * problems recorded so far, then every new event.
   *
   * @param target receives the events
   */
  public void attach(McpStatusListener target) {
    List<McpServerStatus> known;
    List<String> pending;
    synchronized (this) {
      listener = target;
      known = List.copyOf(statuses.values());
      pending = List.copyOf(problems);
      problems.clear();
      warnings.clear();
    }
    known.forEach(target::onStatus);
    pending.forEach(target::onProblem);
  }

  /**
   * Records the state and passes it to the listener, or queues the warning for the terminal.
   *
   * @param status the new state
   * @param warning terminal text of a failure, {@code null} for other states
   */
  private void publish(McpServerStatus status, @Nullable String warning) {
    McpStatusListener current;
    synchronized (this) {
      statuses.put(status.server(), status);
      current = listener;
      if (current == null) {
        if (warning != null) {
          warnings.add(warning);
        }
        return;
      }
    }
    current.onStatus(status);
  }

  /**
   * Prints the warnings recorded since the last call; prints nothing once a listener is
   * attached.
   */
  public void flush() {
    synchronized (this) {
      if (listener != null) {
        return;
      }
    }
    String warning = warnings.poll();
    while (warning != null) {
      terminal.writer().println(new AttributedString("⚠ " + warning, WARNING_STYLE)
          .toAnsi(terminal));
      warning = warnings.poll();
    }
    terminal.writer().flush();
  }

  private static boolean hasCause(Throwable error, Class<? extends Throwable> type) {
    for (Throwable cause = error; cause != null; cause = cause.getCause()) {
      if (type.isInstance(cause)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Message of the innermost cause, which names the actual problem (a missing executable, a
   * refused connection) rather than the wrappers around it.
   *
   * @param error the failure
   * @return short description
   */
  static String describe(Throwable error) {
    Throwable cause = error;
    Throwable next = cause.getCause();
    while (next != null) {
      cause = next;
      next = cause.getCause();
    }
    String message = cause.getMessage();
    return message == null || message.isBlank() ? cause.getClass().getSimpleName() : message;
  }
}
