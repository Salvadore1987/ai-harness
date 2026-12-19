package dev.localllm.harness.application.fixture;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.exception.ProviderConnectionException;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderTestOutcome;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.out.ProviderConnectionPort;

/**
 * Answers every test with a scripted outcome or failure and records what was tried.
 */
public final class FakeProviderConnectionPort implements ProviderConnectionPort {

  private final List<Attempt> attempts = new ArrayList<>();
  private ProviderTestOutcome outcome = new ProviderTestOutcome(List.of(), "OK");
  private @Nullable ProviderConnectionException failure;

  /**
   * Answers the next tests with this outcome.
   *
   * @param outcome models and reply
   * @return this port
   */
  public FakeProviderConnectionPort answering(ProviderTestOutcome outcome) {
    this.outcome = outcome;
    this.failure = null;
    return this;
  }

  /**
   * Fails the next tests.
   *
   * @param failure what to throw
   * @return this port
   */
  public FakeProviderConnectionPort failing(ProviderConnectionException failure) {
    this.failure = failure;
    return this;
  }

  /**
   * The configurations tried, in order.
   *
   * @return attempts
   */
  public List<Attempt> attempts() {
    return List.copyOf(attempts);
  }

  @Override
  public ProviderTestOutcome test(ProviderDefinition definition, @Nullable Secret secret) {
    attempts.add(new Attempt(definition, secret));
    if (failure != null) {
      throw failure;
    }
    return outcome;
  }

  /**
   * One tried configuration.
   *
   * @param definition the configuration
   * @param secret the key sent, {@code null} if none
   */
  public record Attempt(ProviderDefinition definition, @Nullable Secret secret) {
  }
}
