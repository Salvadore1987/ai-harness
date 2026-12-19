package dev.localllm.harness.application.service;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.command.ProviderDraft;
import dev.localllm.harness.application.dto.command.TestProviderCommand;
import dev.localllm.harness.application.dto.result.ProviderTestResult;
import dev.localllm.harness.application.mapper.ProviderConfigurationMapper;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderTestOutcome;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.in.TestProviderUseCase;
import dev.localllm.harness.application.port.out.ProviderConnectionPort;

/**
 * Tries a configuration as entered, saved or not.
 *
 * <p>Without a key in the command the configured key of the provider with the same id is used,
 * but only for the same kind and host: a key is never sent to a server it was not configured for.
 */
public class TestProviderService implements TestProviderUseCase {

  private final ProviderConfigurations configurations;
  private final ProviderConnectionPort connectionPort;
  private final ProviderConfigurationMapper mapper;

  /**
   * Creates the service.
   *
   * @param configurations checks the configuration and finds the configured key
   * @param connectionPort talks to the provider
   * @param mapper describes the outcome
   */
  public TestProviderService(ProviderConfigurations configurations,
      ProviderConnectionPort connectionPort, ProviderConfigurationMapper mapper) {
    this.configurations = configurations;
    this.connectionPort = connectionPort;
    this.mapper = mapper;
  }

  @Override
  public ProviderTestResult execute(TestProviderCommand command) {
    ProviderDraft draft = command.draft();
    ProviderDefinition definition = configurations.resolve(configurations.settings(draft));
    @Nullable Secret key = draft.apiKey() != null ? draft.apiKey() : configuredKey(definition);
    configurations.requireKey(definition, key);
    ProviderTestOutcome outcome = connectionPort.test(definition, key);
    return mapper.toTestResult(definition.provider(), outcome);
  }

  private @Nullable Secret configuredKey(ProviderDefinition definition) {
    return configurations.find(definition.provider())
        .filter(configured -> configured.kind() == definition.kind()
            && configured.baseUrl().getHost().equalsIgnoreCase(definition.baseUrl().getHost()))
        .flatMap(configurations::secret)
        .orElse(null);
  }
}
