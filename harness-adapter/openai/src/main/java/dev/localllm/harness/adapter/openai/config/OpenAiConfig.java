package dev.localllm.harness.adapter.openai.config;

import org.jspecify.annotations.Nullable;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;

/**
 * Binds the OpenAI-compatible settings and registers the reflection the native image needs for
 * them. The API clients are created per provider by the {@code OpenAiCompatibleFactory}; the
 * reflection of the SDK itself is in the {@code reachability-metadata.json} of this module.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OpenAiProperties.class)
@ImportRuntimeHints(OpenAiConfig.OpenAiNativeHints.class)
public class OpenAiConfig {

  /**
   * Reflection that Spring AOT does not register on its own.
   */
  static class OpenAiNativeHints implements RuntimeHintsRegistrar {

    @Override
    public void registerHints(RuntimeHints hints, @Nullable ClassLoader classLoader) {
      // Hibernate Validator reads the components of the validated settings record.
      hints.reflection().registerType(OpenAiProperties.class,
          MemberCategory.ACCESS_DECLARED_FIELDS, MemberCategory.INVOKE_DECLARED_METHODS,
          MemberCategory.INVOKE_DECLARED_CONSTRUCTORS);
    }
  }
}
