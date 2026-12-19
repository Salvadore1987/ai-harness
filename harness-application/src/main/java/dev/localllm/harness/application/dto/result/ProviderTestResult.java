package dev.localllm.harness.application.dto.result;

import java.util.List;

import dev.localllm.harness.application.model.ProviderId;

/**
 * A provider configuration that works.
 *
 * @param provider id of the provider tried
 * @param models names of the models it offers
 * @param reply answer of the default model to a short request
 */
public record ProviderTestResult(ProviderId provider, List<String> models, String reply) {
}
