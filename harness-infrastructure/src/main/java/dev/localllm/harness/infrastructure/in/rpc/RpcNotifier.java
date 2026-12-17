package dev.localllm.harness.infrastructure.in.rpc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcEnvelopeMapper;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcNotificationMapper;

/**
 * Sends notifications to the client. A notification that cannot be written, because the client
 * has gone or no stream is attached yet, is dropped and logged: it never fails the turn.
 */
@Component
public class RpcNotifier {

  /** Level of a {@code log} notification for something the user should notice. */
  public static final String WARN = "warn";

  private static final Logger log = LoggerFactory.getLogger(RpcNotifier.class);

  private final NdjsonWriter writer;
  private final RpcEnvelopeMapper envelopes;
  private final RpcNotificationMapper notifications;

  /**
   * Creates the notifier.
   *
   * @param writer writes the messages
   * @param envelopes wraps params into notifications
   * @param notifications builds the params of {@code log}
   */
  public RpcNotifier(NdjsonWriter writer, RpcEnvelopeMapper envelopes,
      RpcNotificationMapper notifications) {
    this.writer = writer;
    this.envelopes = envelopes;
    this.notifications = notifications;
  }

  /**
   * Sends a notification.
   *
   * @param method notification name
   * @param params notification params
   */
  public void notify(String method, Object params) {
    try {
      writer.send(envelopes.toNotification(method, params));
    } catch (RuntimeException e) {
      log.debug("Notification {} dropped: {}", method, e.getMessage());
    }
  }

  /**
   * Sends a {@code log} notification.
   *
   * @param level {@code info} or {@code warn}
   * @param message text for the user
   */
  public void log(String level, String message) {
    notify("log", notifications.toLog(level, message));
  }
}
