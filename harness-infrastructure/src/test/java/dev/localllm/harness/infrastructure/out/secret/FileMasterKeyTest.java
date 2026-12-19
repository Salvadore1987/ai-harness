package dev.localllm.harness.infrastructure.out.secret;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.localllm.harness.infrastructure.out.file.PrivateFiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileMasterKeyTest {

  @TempDir
  private Path home;

  @Test
  void load_StoredKey_ReturnsTheSameBytesFromAnOwnerOnlyFile() throws IOException {
    // Arrange
    byte[] key = new VaultCipher(new SecureRandom()).newKey();
    Path file = home.resolve("vault.key");
    new FileMasterKey(file).store(key);

    // Act
    byte[] loaded = new FileMasterKey(file).load().orElseThrow();

    // Assert
    assertThat(loaded).isEqualTo(key);
    assertThat(Files.getPosixFilePermissions(file)).isEqualTo(PrivateFiles.OWNER_ONLY);
    assertThat(new FileMasterKey(file).systemProtected()).isFalse();
  }

  @Test
  void load_NoFile_ReturnsNothing() {
    // Act & Assert
    assertThat(new FileMasterKey(home.resolve("vault.key")).load()).isEmpty();
  }

  @Test
  void load_NotBase64_Fails() throws IOException {
    // Arrange
    Path file = home.resolve("vault.key");
    Files.writeString(file, "not base64 !");
    FileMasterKey source = new FileMasterKey(file);

    // Act & Assert
    assertThatThrownBy(source::load).isInstanceOf(IllegalStateException.class);
  }
}
