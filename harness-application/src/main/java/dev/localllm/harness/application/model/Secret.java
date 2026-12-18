package dev.localllm.harness.application.model;

/**
 * A secret value, such as the API key of a provider.
 *
 * <p>The value is read only through {@link #reveal()}: {@link #toString()} hides it, so a secret
 * that ends up in a log line, an error message or a debugger view does not leak.
 */
public final class Secret {

  /** Shortest secret whose last characters are shown as a hint. */
  public static final int HINT_MIN_LENGTH = 8;

  private static final int HINT_LENGTH = 4;

  private final String value;

  private Secret(String value) {
    this.value = value;
  }

  /**
   * Wraps a secret typed or pasted by the user; surrounding spaces and line breaks are removed.
   *
   * @param text the secret as entered
   * @return the secret
   * @throws IllegalArgumentException if the text is blank or has spaces or control characters
   *     inside
   */
  public static Secret of(String text) {
    String stripped = text.strip();
    if (stripped.isEmpty()) {
      throw new IllegalArgumentException("The secret is empty");
    }
    if (stripped.chars().anyMatch(ch -> Character.isWhitespace(ch) || Character.isISOControl(ch))) {
      throw new IllegalArgumentException("The secret has spaces or control characters inside");
    }
    return new Secret(stripped);
  }

  /**
   * Returns the value, to be sent to the provider or stored encrypted.
   *
   * @return the secret value
   */
  public String reveal() {
    return value;
  }

  /**
   * Returns the last four characters, so that the user can tell keys apart.
   *
   * @return the last characters; empty if the secret is shorter than {@value #HINT_MIN_LENGTH}
   *     characters, where they would give away too much of it
   */
  public String hint() {
    return value.length() < HINT_MIN_LENGTH ? "" : value.substring(value.length() - HINT_LENGTH);
  }

  /**
   * Hides the value.
   *
   * @return a placeholder without any character of the secret
   */
  @Override
  public String toString() {
    return "Secret[hidden]";
  }
}
