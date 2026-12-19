package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code provider.test}: the configuration works.
 *
 * @param provider provider id tried
 * @param models names of the models it offers
 * @param reply answer of the default model to a short request
 */
public record ProviderTestResultDto(String provider, List<String> models, String reply) {
}
