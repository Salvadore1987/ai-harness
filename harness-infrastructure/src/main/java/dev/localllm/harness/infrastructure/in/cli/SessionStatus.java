package dev.localllm.harness.infrastructure.in.cli;

import java.util.concurrent.atomic.AtomicInteger;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.GetContextUsageQuery;
import dev.localllm.harness.infrastructure.in.cli.mapper.ReplCliMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;
import dev.localllm.harness.infrastructure.out.console.StatusLine;

/**
 * Builds the status line of a session. The used share of the context is measured in the
 * background, as {@code /context} does it: a provider may have to be asked for the size.
 */
@Component
public class SessionStatus {

  private static final Logger log = LoggerFactory.getLogger(SessionStatus.class);

  private final GetContextUsageQuery getContextUsageQuery;
  private final ReplCliMapper mapper;
  private final AtomicInteger measurements = new AtomicInteger();
  private volatile @Nullable Measured measured;

  /**
   * Creates the component.
   *
   * @param getContextUsageQuery measures the context
   * @param mapper builds the criteria and the line from the CLI state
   */
  public SessionStatus(GetContextUsageQuery getContextUsageQuery, ReplCliMapper mapper) {
    this.getContextUsageQuery = getContextUsageQuery;
    this.mapper = mapper;
  }

  /**
   * Tells what the line shows now.
   *
   * @param session CLI state
   * @return the line; without the share if this session and model have not been measured
   */
  public StatusLine line(SessionState session) {
    Measured last = measured;
    return mapper.toStatusLine(session,
        last != null && last.isOf(session) ? last.percent() : null);
  }

  /**
   * Measures the context again in the background.
   *
   * @param session CLI state
   * @param onChange called when the line has changed, on another thread
   */
  public void refresh(SessionState session, Runnable onChange) {
    SessionState snapshot = session.copy();
    int number = measurements.incrementAndGet();
    Thread.ofVirtual().name("context-usage").start(() -> {
      try {
        int percent = getContextUsageQuery
            .execute(mapper.toContextUsageCriteria(snapshot)).percent();
        if (measurements.get() == number) {
          measured = new Measured(snapshot, percent);
          onChange.run();
        }
      } catch (RuntimeException e) {
        // Nobody has asked for it: the line goes without the share, /context tells the reason.
        log.info("Cannot measure the context: {}", e.getMessage());
      }
    });
  }

  private record Measured(SessionState session, int percent) {

    boolean isOf(SessionState other) {
      return session.getModel().equals(other.getModel())
          && session.getProvider().equals(other.getProvider())
          && session.getSessionId() != null
          && session.getSessionId().equals(other.getSessionId());
    }
  }
}
