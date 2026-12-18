package dev.localllm.harness.infrastructure.out.secret;

import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Consumer;

import javax.crypto.AEADBadTagException;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.out.SecretStorePort;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.out.file.PrivateFiles;
import dev.localllm.harness.infrastructure.out.secret.dto.VaultEntry;
import dev.localllm.harness.infrastructure.out.secret.dto.VaultFile;

/**
 * API keys in {@code <HARNESS_HOME>/vault.json}, each encrypted with AES-256-GCM under a master
 * key kept by a {@link MasterKeySource}.
 *
 * <p>The master key is read on the first key that needs it and created with the first stored
 * key, so a harness without stored keys never touches the Keychain. Messages and logs name the
 * provider, never the key. An entry that does not decrypt — the file was edited, an entry was
 * moved to another provider, or the master key is different — fails loudly instead of reading
 * as a missing key.
 */
@Component
public class VaultSecretStoreAdapter implements SecretStorePort {

  private static final Logger log = LoggerFactory.getLogger(VaultSecretStoreAdapter.class);

  private final Path file;
  private final JsonMapper jsonMapper;
  private final MasterKeySource masterKeySource;
  private final VaultCipher cipher;
  private final Object monitor = new Object();
  private byte @Nullable [] masterKey;

  /**
   * Creates the adapter.
   *
   * @param properties harness settings with the home directory
   * @param jsonMapper mapper of the harness files
   * @param masterKeySource keeps the master key
   * @param cipher encrypts the keys
   */
  public VaultSecretStoreAdapter(HarnessProperties properties,
      @Qualifier("jsonlMapper") JsonMapper jsonMapper, MasterKeySource masterKeySource,
      VaultCipher cipher) {
    this.file = properties.vaultFile().toAbsolutePath().normalize();
    this.jsonMapper = jsonMapper;
    this.masterKeySource = masterKeySource;
    this.cipher = cipher;
  }

  @Override
  public Optional<Secret> find(ProviderId provider) {
    synchronized (monitor) {
      VaultEntry entry = PrivateFiles.locked(file, this::readEntries).get(provider.value());
      if (entry == null) {
        return Optional.empty();
      }
      return Optional.of(Secret.of(decrypt(provider, entry)));
    }
  }

  @Override
  public void put(ProviderId provider, Secret secret) {
    change(entries -> {
      byte[] key = masterKey(!entries.isEmpty());
      VaultCipher.Sealed sealed = cipher.seal(key, provider.value(), secret.reveal());
      entries.put(provider.value(), new VaultEntry(
          Base64.getEncoder().encodeToString(sealed.nonce()),
          Base64.getEncoder().encodeToString(sealed.ciphertext())));
    });
    log.info("Stored the API key of provider {} in {}", provider, file);
  }

  @Override
  public void delete(ProviderId provider) {
    change(entries -> entries.remove(provider.value()));
  }

  private String decrypt(ProviderId provider, VaultEntry entry) {
    VaultCipher.Sealed sealed;
    try {
      sealed = new VaultCipher.Sealed(Base64.getDecoder().decode(entry.nonce()),
          Base64.getDecoder().decode(entry.ciphertext()));
    } catch (IllegalArgumentException | NullPointerException e) {
      throw damaged(provider, e);
    }
    try {
      return cipher.open(masterKey(true), provider.value(), sealed);
    } catch (AEADBadTagException | IllegalArgumentException e) {
      throw damaged(provider, e);
    }
  }

  private IllegalStateException damaged(ProviderId provider, Exception cause) {
    return new IllegalStateException("The API key of provider " + provider + " in " + file
        + " cannot be decrypted: the file was changed or the master key in "
        + masterKeySource.description() + " is different. Enter the key again.", cause);
  }

  // Reads the master key once; creates it only when nothing is encrypted with an older one.
  private byte[] masterKey(boolean mustExist) {
    if (masterKey == null) {
      Optional<byte[]> loaded = masterKeySource.load();
      if (loaded.isEmpty() && mustExist) {
        throw new IllegalStateException("The master key of " + file + " is missing from "
            + masterKeySource.description() + ": the stored API keys cannot be decrypted");
      }
      if (loaded.isPresent() && loaded.get().length != VaultCipher.KEY_BYTES) {
        throw new IllegalStateException("The master key in " + masterKeySource.description()
            + " is not " + VaultCipher.KEY_BYTES + " bytes long");
      }
      masterKey = loaded.orElseGet(this::createMasterKey);
    }
    return masterKey;
  }

  private byte[] createMasterKey() {
    byte[] key = cipher.newKey();
    masterKeySource.store(key);
    if (masterKeySource.systemProtected()) {
      log.info("Created the master key of {} in {}", file, masterKeySource.description());
    } else {
      log.warn("Created the master key of {} in {}: no system key store is used, anyone who can"
          + " read both files can read the API keys", file, masterKeySource.description());
    }
    return key;
  }

  private void change(Consumer<Map<String, VaultEntry>> edit) {
    synchronized (monitor) {
      PrivateFiles.locked(file, () -> {
        Map<String, VaultEntry> entries = new TreeMap<>(readEntries());
        edit.accept(entries);
        PrivateFiles.write(file, jsonMapper.writerWithDefaultPrettyPrinter()
            .writeValueAsString(new VaultFile(VaultFile.CURRENT_VERSION, entries)) + "\n");
        return null;
      });
    }
  }

  private Map<String, VaultEntry> readEntries() {
    Optional<String> text = PrivateFiles.read(file);
    if (text.isEmpty() || text.get().isBlank()) {
      return Map.of();
    }
    try {
      VaultFile content = jsonMapper.readValue(text.get(), VaultFile.class);
      return content.entries() == null ? Map.of() : content.entries();
    } catch (JacksonException e) {
      throw new IllegalStateException("Cannot read " + file + ": " + e.getOriginalMessage(), e);
    }
  }
}
