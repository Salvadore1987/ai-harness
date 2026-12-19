package dev.localllm.harness.application.model;

import java.util.Objects;
import java.util.UUID;

import com.fasterxml.uuid.Generators;

/**
 * Identifier of a knowledge collection; also the name of its folder.
 *
 * @param value UUIDv7 value
 */
public record KnowledgeCollectionId(UUID value) {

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
    return new KnowledgeCollectionId(Generators.timeBasedEpochGenerator().generate());
  }

  @Override
  public String toString() {
    return value.toString();
  }
}
