package dev.localllm.harness.application.model;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

/**
 * A setting of a provider that only its kind knows, such as the path to {@code claude} of a
 * Claude Code provider. The preset declares the options of its providers; the harness checks and
 * stores their values, the module of the kind reads them.
 *
 * @param name name of the option, such as {@code executable}
 * @param type values the option takes
 * @param choices values of a {@link ProviderOptionType#CHOICE} option; empty for other types
 * @param defaultValue value used while the user sets none; {@code null} for none
 */
public record ProviderOption(
    String name,
    ProviderOptionType type,
    List<ProviderOptionChoice> choices,
    @Nullable String defaultValue) {

  private static final Pattern POSITIVE_INTEGER = Pattern.compile("[1-9][0-9]{0,8}");

  /**
   * Makes the choices immutable.
   *
   * @param name option name
   * @param type values the option takes
   * @param choices values of a choice
   * @param defaultValue value used while none is set
   */
  public ProviderOption {
    choices = List.copyOf(choices);
  }

  /**
   * Creates an option without choices.
   *
   * @param name option name
   * @param type {@link ProviderOptionType#TEXT} or {@link ProviderOptionType#POSITIVE_INTEGER}
   * @return the option without a default value
   */
  public static ProviderOption of(String name, ProviderOptionType type) {
    return new ProviderOption(name, type, List.of(), null);
  }

  /**
   * Whether a value fits this option.
   *
   * @param value the value
   * @return {@code true} if the option takes it
   */
  public boolean accepts(String value) {
    return switch (type) {
      case TEXT -> !value.isBlank() && value.chars().noneMatch(ch -> ch == '\r' || ch == '\n'
          || ch == 0);
      case CHOICE -> choice(value).isPresent();
      case POSITIVE_INTEGER -> POSITIVE_INTEGER.matcher(value).matches();
    };
  }

  /**
   * Looks up a value among the choices.
   *
   * @param value the value
   * @return the choice; empty if the option has no such choice
   */
  public Optional<ProviderOptionChoice> choice(String value) {
    return choices.stream().filter(choice -> choice.value().equals(value)).findFirst();
  }
}
