package dev.localllm.harness.infrastructure.in.cli;

import picocli.CommandLine;

import dev.localllm.harness.infrastructure.in.shared.SessionMode;

/**
 * Converts the value of {@code --mode} case-insensitively.
 */
public class SessionModeConverter implements CommandLine.ITypeConverter<SessionMode> {

  @Override
  public SessionMode convert(String value) {
    return SessionMode.find(value).orElseThrow(() -> new CommandLine.TypeConversionException(
        "expected " + SessionMode.AGENT_MODES + ", got '" + value + "'"));
  }
}
