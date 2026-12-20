package dev.localllm.harness.application.model;

import java.util.Objects;
import java.util.UUID;

import com.fasterxml.uuid.Generators;
import com.fasterxml.uuid.impl.TimeBasedEpochGenerator;

/**
 * Identifier of a knowledge collection; also the name of its folder.
 *
 * @param value UUIDv7 value
 */
public record KnowledgeCollectionId(UUID value) {

  // One generator, so ids made in the same millisecond still sort in creation order.
  private static final TimeBasedEpochGenerator GENERATOR = Generators.timeBasedEpochGenerator();

  /**
   * Validates the identifier value.
   *
   * @param value the UUIDv7 value
   */
  public KnowledgeCollectionId {
    Objects.requireNonNull(value, "value");
  }

  /**
   * Generates a new identifier.
   *
   * @return a fresh UUIDv7-based identifier
   */
  public static KnowledgeCollectionId newId() {
    return new KnowledgeCollectionId(GENERATOR.generate());
  }

  @Override
  public String toString() {
    return value.toString();
  }
}
