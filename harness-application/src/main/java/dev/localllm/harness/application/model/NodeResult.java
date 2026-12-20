package dev.localllm.harness.application.model;

import java.time.Duration;

import org.jspecify.annotations.Nullable;

/**
 * How a visit of an agent node ended, unless it failed.
 *
 * @param answer last answer of the agent
 * @param outcome the chosen outcome; {@code null} if the visit was cancelled
 * @param usage prompt tokens of the last model request and all generated tokens
 * @param elapsed wall-clock duration, tools included
 */
public record NodeResult(
    String answer,
    @Nullable String outcome,
    TokenUsage usage,
    Duration elapsed) {
}
