package dev.localllm.harness.application.port.out;

import java.util.List;
import java.util.Optional;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderInfo;

/**
 * Tells which LLM providers exist and whether they can be used.
 */
public interface ProviderCatalogPort {

  /**
   * Returns every provider the harness is built with, available or not.
   *
   * @return providers ordered by kind, then by id
   */
  List<ProviderInfo> listProviders();

  /**
   * Looks up one provider, available or not.
   *
   * @param provider id of the provider
   * @return the provider, empty if no such provider is configured
   */
  default Optional<ProviderInfo> find(ProviderId provider) {
    return listProviders().stream().filter(info -> info.provider().equals(provider)).findFirst();
  }
}
