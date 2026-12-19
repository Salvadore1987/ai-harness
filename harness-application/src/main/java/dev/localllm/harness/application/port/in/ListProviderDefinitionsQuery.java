package dev.localllm.harness.application.port.in;

import java.util.List;

import dev.localllm.harness.application.dto.query.ListProviderDefinitionsCriteria;
import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;

/**
 * Lists the configurations of the providers, stored and from the environment.
 */
public interface ListProviderDefinitionsQuery {

  /**
   * Returns the configurations without the keys, a stored provider in place of an environment
   * one with the same id.
   *
   * @param criteria kind filter
   * @return configurations ordered by kind, then by id
   */
  List<ProviderDefinitionResult> execute(ListProviderDefinitionsCriteria criteria);
}
