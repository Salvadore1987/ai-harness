package dev.localllm.harness.application.model;

import java.util.Objects;
import java.util.UUID;

import com.fasterxml.uuid.Generators;

/**
 * Identifier of a workflow run, backed by a time-ordered UUIDv7.
 *
 * @param value the UUIDv7 value
 */
public record WorkflowRunId(UUID value) {

  /**
   * Validates the identifier value.
   *
   * @param value the UUIDv7 value
   */
  public WorkflowRunId {
    Objects.requireNonNull(value, "value");
  }

  /**
   * Generates a new run identifier.
   *
   * @return a fresh UUIDv7-based identifier
   */
  public static WorkflowRunId newId() {
    return new WorkflowRunId(Generators.timeBasedEpochGenerator().generate());
  }

  @Override
  public String toString() {
    return value.toString();
  }
}
