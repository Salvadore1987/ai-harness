package dev.localllm.harness.infrastructure.in.cli;

import java.util.Optional;
import picocli.CommandLine;

import dev.localllm.harness.application.model.ProviderId;

/**
 * Converts {@code --provider <id>}, such as {@code ollama} or {@code anthropic}, case ignored.
 * Whether a provider with the id is configured is checked when the CLI switches to it.
 */
public class ProviderIdConverter implements CommandLine.ITypeConverter<ProviderId> {

  @Override
  public ProviderId convert(String value) {
    return parse(value).orElseThrow(() -> new CommandLine.TypeConversionException(
        "expected a provider id such as ollama or anthropic, got '" + value + "'"));
  }

  /**
   * Parses a provider id typed by the user.
   *
   * @param value the id in any case, such as {@code Anthropic}
   * @return the id, empty if the text is not a valid id
   */
  static Optional<ProviderId> parse(String value) {
    try {
      return Optional.of(ProviderId.of(value));
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }
}
