package dev.localllm.harness.infrastructure.out.secret.dto;

import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * Content of {@code vault.json}.
 *
 * @param version format version, {@value #CURRENT_VERSION}
 * @param entries encrypted keys by provider id
 */
public record VaultFile(int version, @Nullable Map<String, VaultEntry> entries) {

  /** Version this harness writes. */
  public static final int CURRENT_VERSION = 1;
}
