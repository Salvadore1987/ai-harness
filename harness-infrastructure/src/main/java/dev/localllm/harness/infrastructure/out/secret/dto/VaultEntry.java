package dev.localllm.harness.infrastructure.out.secret.dto;

import org.jspecify.annotations.Nullable;

/**
 * One encrypted key of {@code vault.json}.
 *
 * @param nonce Base64 of the 12-byte GCM nonce, new for every write
 * @param ciphertext Base64 of the encrypted key followed by the 16-byte GCM tag
 */
public record VaultEntry(@Nullable String nonce, @Nullable String ciphertext) {
}
