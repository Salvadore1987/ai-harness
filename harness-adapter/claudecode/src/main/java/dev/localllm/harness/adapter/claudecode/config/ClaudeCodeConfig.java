package dev.localllm.harness.adapter.claudecode.config;

import dev.localllm.harness.adapter.claudecode.dto.McpStatusDto;
import dev.localllm.harness.adapter.claudecode.dto.ResultEventDto;
import org.jspecify.annotations.Nullable;
import org.springframework.aot.hint.BindingReflectionHintsRegistrar;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;

/**
 * Binds the Claude Code settings and registers the reflection the native image needs for them.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ClaudeCodeProperties.class)
@ImportRuntimeHints(ClaudeCodeConfig.ClaudeCodeNativeHints.class)
public class ClaudeCodeConfig {

  /**
   * Reflection that Spring AOT does not register on its own.
   */
  static class ClaudeCodeNativeHints implements RuntimeHintsRegistrar {

    @Override
    public void registerHints(RuntimeHints hints, @Nullable ClassLoader classLoader) {
      // Hibernate Validator reads the components of the validated settings record.
      hints.reflection().registerType(ClaudeCodeProperties.class,
          MemberCategory.ACCESS_DECLARED_FIELDS, MemberCategory.INVOKE_DECLARED_METHODS,
          MemberCategory.INVOKE_DECLARED_CONSTRUCTORS);
      // Jackson reads the result of a turn and the answer to mcp_status into records; the
      // registrar follows their components (usage, model usage, server states).
      new BindingReflectionHintsRegistrar()
          .registerReflectionHints(hints.reflection(), ResultEventDto.class, McpStatusDto.class);
    }
  }
}
