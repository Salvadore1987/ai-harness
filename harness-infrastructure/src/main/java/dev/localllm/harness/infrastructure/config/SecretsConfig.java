package dev.localllm.harness.infrastructure.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Locale;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import dev.localllm.harness.infrastructure.out.secret.FileMasterKey;
import dev.localllm.harness.infrastructure.out.secret.MacKeychainMasterKey;
import dev.localllm.harness.infrastructure.out.secret.MasterKeySource;
import dev.localllm.harness.infrastructure.out.secret.ProcessCommandRunner;
import dev.localllm.harness.infrastructure.out.secret.VaultCipher;

/**
 * Beans of the encrypted key storage.
 */
@Configuration(proxyBeanMethods = false)
public class SecretsConfig {

  /**
   * Chooses where the master key is kept; nothing is read until a key is needed.
   *
   * @param properties harness settings with the key store and the home directory
   * @return the master key source
   */
  @Bean
  public MasterKeySource masterKeySource(HarnessProperties properties) {
    boolean keychain = switch (properties.secrets().masterKey()) {
      case KEYCHAIN -> true;
      case FILE -> false;
      case AUTO -> keychainAvailable();
    };
    return keychain
        ? new MacKeychainMasterKey(new ProcessCommandRunner())
        : new FileMasterKey(properties.vaultKeyFile());
  }

  /**
   * AES-GCM cipher of the vault.
   *
   * @return the cipher with a strong random source
   */
  @Bean
  public VaultCipher vaultCipher() {
    return new VaultCipher(new SecureRandom());
  }

  private static boolean keychainAvailable() {
    return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac")
        && Files.isExecutable(Path.of(MacKeychainMasterKey.SECURITY));
  }
}
