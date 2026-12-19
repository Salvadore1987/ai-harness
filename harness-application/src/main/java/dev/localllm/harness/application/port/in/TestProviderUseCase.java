package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.TestProviderCommand;
import dev.localllm.harness.application.dto.result.ProviderTestResult;

/**
 * Tries a provider configuration before or after it is saved.
 */
public interface TestProviderUseCase {

  /**
   * Checks the configuration, lists the models and sends a short request to the default model.
   *
   * @param command the configuration; without a key, the stored or environment key of the
   *     provider is used
   * @return the models and the answer
   * @throws dev.localllm.harness.application.exception.InvalidProviderDefinitionException if the
   *     configuration cannot be used
   * @throws dev.localllm.harness.application.exception.ProviderConnectionException if the
   *     provider does not answer as expected
   */
  ProviderTestResult execute(TestProviderCommand command);
}
