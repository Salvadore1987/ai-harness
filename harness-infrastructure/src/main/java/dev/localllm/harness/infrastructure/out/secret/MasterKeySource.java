package dev.localllm.harness.infrastructure.out.secret;

import java.util.Optional;

/**
 * Keeps the 256-bit master key that encrypts {@code vault.json}.
 */
public interface MasterKeySource {

  /**
   * Reads the master key.
   *
   * @return the key, empty if none is stored yet
   * @throws IllegalStateException if the store cannot be read
   */
  Optional<byte[]> load();

  /**
   * Stores a new master key.
   *
   * @param key the key, 32 bytes
   * @throws IllegalStateException if the store cannot be written
   */
  void store(byte[] key);

  /**
   * Where the key is kept, for messages, such as {@code macOS Keychain}.
   *
   * @return description
   */
  String description();

  /**
   * Whether the operating system protects the key; a plain file only has its permissions.
   *
   * @return {@code true} for a system key store
   */
  boolean systemProtected();
}
