package dev.localllm.harness.infrastructure.out.secret;

import java.nio.file.Path;
import java.util.Base64;
import java.util.Optional;

import dev.localllm.harness.infrastructure.out.file.PrivateFiles;

/**
 * Master key in a file readable by the user only, for systems without a supported key store.
 * Anyone who can read the file and {@code vault.json} can read the keys.
 */
public class FileMasterKey implements MasterKeySource {

  private final Path file;

  /**
   * Creates the source.
   *
   * @param file the key file, such as {@code <HARNESS_HOME>/vault.key}
   */
  public FileMasterKey(Path file) {
    this.file = file.toAbsolutePath().normalize();
  }

  @Override
  public Optional<byte[]> load() {
    return PrivateFiles.read(file).map(text -> {
      try {
        return Base64.getDecoder().decode(text.strip());
      } catch (IllegalArgumentException e) {
        throw new IllegalStateException("The master key in " + file + " is not Base64", e);
      }
    });
  }

  @Override
  public void store(byte[] key) {
    PrivateFiles.write(file, Base64.getEncoder().encodeToString(key) + "\n");
  }

  @Override
  public String description() {
    return "file " + file;
  }

  @Override
  public boolean systemProtected() {
    return false;
  }
}
