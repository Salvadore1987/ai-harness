package dev.localllm.harness.application.model;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import com.fasterxml.uuid.Generators;

/**
 * Identifier of a memory entry.
 *
 * @param value UUIDv7 value
 */
public record MemoryId(UUID value) {

  /** Length of the short form shown to the user and the model. */
  public static final int SHORT_LENGTH = 8;

  /**
   * Validates the identifier value.
   *
   * @param value the UUIDv7 value
   */
  public MemoryId {
    Objects.requireNonNull(value, "value");
  }

  /**
   * Generates a new identifier.
   *
   * @return a fresh UUIDv7-based identifier
   */
  public static MemoryId newId() {
    return new MemoryId(Generators.timeBasedEpochGenerator().generate());
  }

  /**
   * Short form: the last characters, which are random in a UUIDv7, unlike its leading
   * timestamp shared by entries saved close together.
   *
   * @return last {@value #SHORT_LENGTH} hex digits
   */
  public String shortId() {
    String text = toString();
    return text.substring(text.length() - SHORT_LENGTH);
  }

  /**
   * Tells whether a reference typed by the user or the model names this entry.
   *
   * @param reference full id or its short form, in any case
   * @return whether it matches
   */
  public boolean matches(String reference) {
    String normalized = reference.strip().toLowerCase(Locale.ROOT);
    return normalized.equals(toString()) || normalized.equals(shortId());
  }

  @Override
  public String toString() {
    return value.toString();
  }
}
