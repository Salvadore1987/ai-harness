package dev.localllm.harness.infrastructure.out.secret;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Optional;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.infrastructure.CapturedLogs;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.out.file.PrivateFiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VaultSecretStoreAdapterTest {

  private static final ProviderId OPENAI = new ProviderId("openai");
  private static final ProviderId GROK = new ProviderId("grok");
  private static final String OPENAI_KEY = "sk-proj-openai-1234abcd";
  private static final String GROK_KEY = "xai-grok-5678efgh";

  private final JsonMapper json = JsonMapper.builder().build();
  private final CountingMasterKey masterKey = new CountingMasterKey();

  @TempDir
  private Path home;

  @Test
  void find_KeyStoredByAnotherProcess_DecryptsIt() {
    // Arrange
    adapter().put(OPENAI, Secret.of(OPENAI_KEY));

    // Act
    Optional<Secret> found = adapter().find(OPENAI);

    // Assert
    assertThat(found).map(Secret::reveal).hasValue(OPENAI_KEY);
  }

  @Test
  void put_AnyKey_WritesOnlyCiphertextToAnOwnerOnlyFile() throws IOException {
    // Act
    adapter().put(OPENAI, Secret.of(OPENAI_KEY));

    // Assert
    Path vault = home.resolve("vault.json");
    assertThat(Files.readString(vault)).contains("\"openai\"").doesNotContain(OPENAI_KEY)
        .doesNotContain("1234abcd");
    assertThat(Files.getPosixFilePermissions(vault)).isEqualTo(PrivateFiles.OWNER_ONLY);
    assertThat(masterKey.stores).isEqualTo(1);
  }

  @Test
  void put_SameKeyTwice_UsesANewNonceEachTime() {
    // Arrange
    VaultSecretStoreAdapter adapter = adapter();
    adapter.put(OPENAI, Secret.of(OPENAI_KEY));
    String first = entry(OPENAI).get("nonce").asString();

    // Act
    adapter.put(OPENAI, Secret.of(OPENAI_KEY));

    // Assert
    assertThat(entry(OPENAI).get("nonce").asString()).isNotEqualTo(first);
    assertThat(masterKey.stores).isEqualTo(1);
  }

  @Test
  void find_EntryMovedToAnotherProvider_FailsWithoutTheKey() throws IOException {
    // Arrange
    VaultSecretStoreAdapter adapter = adapter();
    adapter.put(OPENAI, Secret.of(OPENAI_KEY));
    adapter.put(GROK, Secret.of(GROK_KEY));
    ObjectNode root = (ObjectNode) json.readTree(vaultText());
    ((ObjectNode) root.get("entries")).set("grok", root.get("entries").get("openai"));
    Files.writeString(home.resolve("vault.json"), json.writeValueAsString(root));

    // Act & Assert
    assertThatThrownBy(() -> adapter().find(GROK))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("grok")
        .hasMessageNotContaining(OPENAI_KEY)
        .hasRootCauseInstanceOf(javax.crypto.AEADBadTagException.class);
  }

  @Test
  void find_CiphertextChanged_Fails() throws IOException {
    // Arrange
    adapter().put(OPENAI, Secret.of(OPENAI_KEY));
    ObjectNode root = (ObjectNode) json.readTree(vaultText());
    ObjectNode entry = (ObjectNode) root.get("entries").get("openai");
    String ciphertext = entry.get("ciphertext").asString();
    entry.put("ciphertext", (ciphertext.charAt(0) == 'A' ? "B" : "A") + ciphertext.substring(1));
    Files.writeString(home.resolve("vault.json"), json.writeValueAsString(root));

    // Act & Assert
    assertThatThrownBy(() -> adapter().find(OPENAI))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("cannot be decrypted");
  }

  @Test
  void find_AnotherMasterKey_Fails() {
    // Arrange
    adapter().put(OPENAI, Secret.of(OPENAI_KEY));
    masterKey.key = new VaultCipher(new SecureRandom()).newKey();

    // Act & Assert
    assertThatThrownBy(() -> adapter().find(OPENAI))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void find_ProviderWithoutKey_NeverReadsTheMasterKey() {
    // Act
    Optional<Secret> found = adapter().find(OPENAI);

    // Assert
    assertThat(found).isEmpty();
    assertThat(masterKey.loads).isZero();
  }

  @Test
  void put_MasterKeyLostWhileKeysAreStored_FailsInsteadOfCreatingANewOne() {
    // Arrange
    adapter().put(OPENAI, Secret.of(OPENAI_KEY));
    masterKey.key = null;
    VaultSecretStoreAdapter adapter = adapter();
    Secret grok = Secret.of(GROK_KEY);

    // Act & Assert
    assertThatThrownBy(() -> adapter.put(GROK, grok))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("missing");
    assertThat(masterKey.stores).isEqualTo(1);
  }

  @Test
  void delete_StoredKey_RemovesOnlyIt() {
    // Arrange
    VaultSecretStoreAdapter adapter = adapter();
    adapter.put(OPENAI, Secret.of(OPENAI_KEY));
    adapter.put(GROK, Secret.of(GROK_KEY));

    // Act
    adapter.delete(OPENAI);

    // Assert
    assertThat(adapter().find(OPENAI)).isEmpty();
    assertThat(adapter().find(GROK)).map(Secret::reveal).hasValue(GROK_KEY);
  }

  @Test
  void putAndFind_IncludingAFailure_NeverLogTheKey() throws IOException {
    // Arrange
    try (CapturedLogs logs = new CapturedLogs(VaultSecretStoreAdapter.class)) {
      VaultSecretStoreAdapter adapter = adapter();
      adapter.put(OPENAI, Secret.of(OPENAI_KEY));
      adapter.find(OPENAI);
      Files.writeString(home.resolve("vault.json"),
          vaultText().replace("\"openai\"", "\"grok\""));

      // Act
      assertThatThrownBy(() -> adapter().find(GROK)).isInstanceOf(IllegalStateException.class);

      // Assert
      assertThat(logs.text()).contains("Stored the API key of provider openai")
          .doesNotContain(OPENAI_KEY).doesNotContain("1234abcd");
    }
  }

  private VaultSecretStoreAdapter adapter() {
    return new VaultSecretStoreAdapter(TestProperties.create(home, false), json, masterKey,
        new VaultCipher(new SecureRandom()));
  }

  private String vaultText() throws IOException {
    return Files.readString(home.resolve("vault.json"), StandardCharsets.UTF_8);
  }

  private JsonNode entry(ProviderId provider) {
    try {
      return json.readTree(vaultText()).get("entries").get(provider.value());
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Master key in memory that counts reads and writes. */
  private static final class CountingMasterKey implements MasterKeySource {

    private byte @Nullable [] key;
    private int loads;
    private int stores;

    @Override
    public Optional<byte[]> load() {
      loads++;
      return Optional.ofNullable(key);
    }

    @Override
    public void store(byte[] key) {
      stores++;
      this.key = key.clone();
    }

    @Override
    public String description() {
      return "memory";
    }

    @Override
    public boolean systemProtected() {
      return true;
    }
  }
}
