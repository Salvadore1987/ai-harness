package dev.localllm.harness.application.model;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Identifier of a configured LLM provider, such as {@code ollama}, {@code anthropic} or
 * {@code grok-work}: a lower-case slug of letters, digits and hyphens, at most 32 characters.
 *
 * <p>Sessions, thinking state and errors refer to the provider by this id; the protocol it speaks
 * is its {@link ProviderKind}.
 *
 * @param value the slug
 */
public record ProviderId(String value) {

  // Declared before the constants below, which are validated against it.
  private static final Pattern SLUG = Pattern.compile("[a-z0-9][a-z0-9-]{0,31}");

  /** Built-in provider of the local Ollama server. */
  public static final ProviderId OLLAMA = new ProviderId("ollama");

  /** Built-in provider of the Claude API configured from the environment. */
  public static final ProviderId ANTHROPIC = new ProviderId("anthropic");

  /**
   * Creates the id.
   *
   * @param value the slug
   * @throws IllegalArgumentException if the value is not a slug
   */
  public ProviderId {
    if (!SLUG.matcher(value).matches()) {
      throw new IllegalArgumentException("Invalid provider id '" + value
          + "': expected lower-case letters, digits and hyphens, at most 32 characters");
    }
  }

  /**
   * Parses an id typed by the user or stored by an older version: surrounding spaces are removed
   * and upper case is lowered, so {@code OLLAMA} becomes {@code ollama}.
   *
   * @param text the id as written
   * @return the id
   * @throws IllegalArgumentException if the text is not a slug
   */
  public static ProviderId of(String text) {
    return new ProviderId(text.strip().toLowerCase(Locale.ROOT));
  }

  /**
   * Returns the slug, so that the id reads naturally in messages.
   *
   * @return the slug
   */
  @Override
  public String toString() {
    return value;
  }
}
