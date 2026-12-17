package dev.localllm.harness.infrastructure.in.cli;

import java.util.Locale;

import picocli.CommandLine;

import dev.localllm.harness.infrastructure.in.shared.SessionMode;

/**
 * Converts {@code --mode chat|agent} case-insensitively.
 */
public class SessionModeConverter implements CommandLine.ITypeConverter<SessionMode> {

  @Override
  public SessionMode convert(String value) {
    try {
      return SessionMode.valueOf(value.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new CommandLine.TypeConversionException(
          "expected chat or agent, got '" + value + "'");
    }
  }
}
