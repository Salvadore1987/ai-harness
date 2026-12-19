package dev.localllm.harness.adapter.anthropic.config;

import org.jspecify.annotations.Nullable;
import org.springframework.aot.hint.BindingReflectionHintsRegistrar;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;

import dev.localllm.harness.adapter.anthropic.dto.StoredBlock;
import dev.localllm.harness.adapter.anthropic.dto.StoredTurn;

/**
 * Binds the Anthropic settings and registers the reflection the native image needs for them. The
 * Claude API clients are created per provider by the {@code AnthropicProviderFactory}.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AnthropicProperties.class)
@ImportRuntimeHints(AnthropicConfig.AnthropicNativeHints.class)
public class AnthropicConfig {

  /**
   * Reflection that Spring AOT does not register on its own.
   */
  static class AnthropicNativeHints implements RuntimeHintsRegistrar {

    @Override
    public void registerHints(RuntimeHints hints, @Nullable ClassLoader classLoader) {
      // Hibernate Validator reads the components of the validated settings record.
      hints.reflection().registerType(AnthropicProperties.class,
          MemberCategory.ACCESS_DECLARED_FIELDS, MemberCategory.INVOKE_DECLARED_METHODS,
          MemberCategory.INVOKE_DECLARED_CONSTRUCTORS);
      // Jackson writes and reads the stored answers kept as provider state.
      new BindingReflectionHintsRegistrar()
          .registerReflectionHints(hints.reflection(), StoredTurn.class, StoredBlock.class);
    }
  }
}
