package dev.localllm.harness.adapter.openai.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.aot.hint.TypeReference;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;

/**
 * Binds the OpenAI-compatible settings and registers the reflection the native image needs for
 * them. The API clients are created per provider by the {@code OpenAiCompatibleFactory}; the
 * reflection of the SDK's Jackson and Kotlin machinery is in the
 * {@code reachability-metadata.json} of this module.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OpenAiProperties.class)
@ImportRuntimeHints(OpenAiConfig.OpenAiNativeHints.class)
public class OpenAiConfig {

  /**
   * Reflection that Spring AOT does not register on its own.
   *
   * <p>The SDK reads and writes its models with Jackson and Kotlin reflection: every optional
   * part of an answer (such as the token details of the usage) and every part of a request
   * (such as the content of an earlier assistant message) is a class reached only by
   * reflection. A traced metadata file misses the parts its run did not see, so the models of
   * the packages the adapter uses are registered whole, by name, without loading them.
   */
  static class OpenAiNativeHints implements RuntimeHintsRegistrar {

    /** Model packages of chat completions, their usage, the model list and the shared types. */
    static final List<String> MODEL_CLASSES = List.of(
        "classpath*:com/openai/core/**/*.class",
        "classpath*:com/openai/models/*.class",
        "classpath*:com/openai/models/chat/completions/**/*.class",
        "classpath*:com/openai/models/completions/**/*.class",
        "classpath*:com/openai/models/models/**/*.class");

    private static final MemberCategory[] MODEL_MEMBERS = {
        MemberCategory.INVOKE_DECLARED_CONSTRUCTORS, MemberCategory.INVOKE_DECLARED_METHODS,
        MemberCategory.ACCESS_DECLARED_FIELDS};

    @Override
    public void registerHints(RuntimeHints hints, @Nullable ClassLoader classLoader) {
      // Hibernate Validator reads the components of the validated settings record.
      hints.reflection().registerType(OpenAiProperties.class,
          MemberCategory.ACCESS_DECLARED_FIELDS, MemberCategory.INVOKE_DECLARED_METHODS,
          MemberCategory.INVOKE_DECLARED_CONSTRUCTORS);
      for (String className : modelClasses(classLoader)) {
        hints.reflection().registerType(TypeReference.of(className), MODEL_MEMBERS);
      }
    }

    /**
     * Names the model classes of the SDK on the class path.
     *
     * @param classLoader class loader of the build
     * @return binary names, such as {@code com.openai.models.completions.CompletionUsage}
     */
    static List<String> modelClasses(@Nullable ClassLoader classLoader) {
      PathMatchingResourcePatternResolver resolver =
          new PathMatchingResourcePatternResolver(classLoader);
      try {
        List<String> names = new ArrayList<>();
        for (String pattern : MODEL_CLASSES) {
          for (Resource resource : resolver.getResources(pattern)) {
            String name = className(resource);
            if (name != null) {
              names.add(name);
            }
          }
        }
        return names;
      } catch (IOException error) {
        throw new UncheckedIOException("cannot list the OpenAI SDK models", error);
      }
    }

    private static @Nullable String className(Resource resource) throws IOException {
      String url = resource.getURL().toString();
      int start = url.lastIndexOf("com/openai/");
      if (start < 0 || url.endsWith("module-info.class") || url.endsWith("package-info.class")) {
        return null;
      }
      return url.substring(start, url.length() - ".class".length()).replace('/', '.');
    }
  }
}
