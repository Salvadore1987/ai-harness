package dev.localllm.harness.infrastructure.out.provider.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.jspecify.annotations.Nullable;

/**
 * Content of {@code providers.json}.
 *
 * @param version format version, {@value #CURRENT_VERSION}
 * @param providers stored providers in the order they were added
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ProvidersFile(int version, @Nullable List<StoredProvider> providers) {

  /** Version this harness writes. */
  public static final int CURRENT_VERSION = 1;
}
