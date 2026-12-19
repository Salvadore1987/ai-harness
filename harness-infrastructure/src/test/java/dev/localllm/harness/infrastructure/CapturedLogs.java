package dev.localllm.harness.infrastructure;

import java.io.StringWriter;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.WriterAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.layout.PatternLayout;

/**
 * Collects every log line of a package while open, with the stack traces of the exceptions.
 */
public final class CapturedLogs implements AutoCloseable {

  private static final String APPENDER = "captured";

  private final StringWriter text = new StringWriter();
  private final LoggerContext context = (LoggerContext) LogManager.getContext(false);
  private final String packageName;

  /**
   * Starts collecting.
   *
   * @param type a class of the package to watch
   */
  public CapturedLogs(Class<?> type) {
    this.packageName = type.getPackageName();
    Configuration configuration = context.getConfiguration();
    WriterAppender appender = WriterAppender.newBuilder()
        .setName(APPENDER)
        .setTarget(text)
        .setLayout(PatternLayout.newBuilder().withPattern("%level %logger %msg%n%throwable%n")
            .withConfiguration(configuration).build())
        .setConfiguration(configuration)
        .build();
    appender.start();
    configuration.addAppender(appender);
    LoggerConfig logger = new LoggerConfig(packageName, Level.ALL, false);
    logger.addAppender(appender, Level.ALL, null);
    configuration.addLogger(packageName, logger);
    context.updateLoggers();
  }

  /**
   * Everything logged so far.
   *
   * @return the log lines
   */
  public String text() {
    return text.toString();
  }

  @Override
  public void close() {
    Configuration configuration = context.getConfiguration();
    configuration.removeLogger(packageName);
    configuration.getAppenders().remove(APPENDER);
    context.updateLoggers();
  }
}
