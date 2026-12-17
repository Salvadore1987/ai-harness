package dev.localllm.harness.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Settings of the desktop RPC adapter.
 */
@Configuration(proxyBeanMethods = false)
public class RpcConfig {

  /**
   * JSON mapper of the desktop protocol, separate from the JSONL session format: unknown members
   * are ignored so that a newer client can add fields, and an empty result is written as
   * {@code {}}. Not a default candidate: other JSON users, such as the HTTP message converters,
   * keep resolving their single {@code JsonMapper}; the adapter asks for this one by name.
   *
   * @return the mapper
   */
  @Bean(defaultCandidate = false)
  public JsonMapper rpcJsonMapper() {
    return JsonMapper.builder()
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .disable(SerializationFeature.FAIL_ON_EMPTY_BEANS)
        .build();
  }
}
