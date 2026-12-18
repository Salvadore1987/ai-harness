package dev.localllm.harness.infrastructure.out.secret;

import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

/**
 * Master key in the macOS Keychain: a generic password of service {@value #SERVICE}, read and
 * written with {@code /usr/bin/security}, so that the native image needs no native library.
 *
 * <p>The key is written through the interactive mode of {@code security}, which reads the command
 * from the standard input: the key never appears in the arguments that {@code ps} shows.
 */
public class MacKeychainMasterKey implements MasterKeySource {

  /** Keychain service of the harness. */
  public static final String SERVICE = "dev.localllm.harness";

  /** Keychain account of the master key. */
  public static final String ACCOUNT = "vault-master-key";

  /** Path of the Keychain command line tool. */
  public static final String SECURITY = "/usr/bin/security";

  /** Exit code of {@code security} for a missing item. */
  static final int ITEM_NOT_FOUND = 44;

  private final CommandRunner runner;
  private final String service;

  /**
   * Creates the source for the harness service.
   *
   * @param runner runs {@code security}
   */
  public MacKeychainMasterKey(CommandRunner runner) {
    this(runner, SERVICE);
  }

  /**
   * Creates the source for a given service, for tests against a real Keychain.
   *
   * @param runner runs {@code security}
   * @param service Keychain service
   */
  public MacKeychainMasterKey(CommandRunner runner, String service) {
    this.runner = runner;
    this.service = service;
  }

  @Override
  public Optional<byte[]> load() {
    CommandRunner.Result result = runner.run(List.of(SECURITY, "find-generic-password",
        "-s", service, "-a", ACCOUNT, "-w"), "");
    if (result.exitCode() == ITEM_NOT_FOUND) {
      return Optional.empty();
    }
    if (result.exitCode() != 0) {
      throw new IllegalStateException("Cannot read the master key from the Keychain (exit "
          + result.exitCode() + "): " + result.error().strip());
    }
    try {
      return Optional.of(Base64.getDecoder().decode(result.output().strip()));
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException("The master key in the Keychain is not Base64", e);
    }
  }

  @Override
  public void store(byte[] key) {
    String encoded = Base64.getEncoder().encodeToString(key);
    CommandRunner.Result result = runner.run(List.of(SECURITY, "-i"),
        "add-generic-password -U -s " + service + " -a " + ACCOUNT
            + " -l \"Local LLM Harness vault\" -w " + encoded + "\n");
    // In the interactive mode a failed command does not change the exit code: read it back.
    if (result.exitCode() != 0 || !load().map(stored -> Arrays.equals(stored, key))
        .orElse(false)) {
      throw new IllegalStateException("Cannot store the master key in the Keychain: "
          + result.error().strip());
    }
  }

  @Override
  public String description() {
    return "macOS Keychain (" + service + ")";
  }

  @Override
  public boolean systemProtected() {
    return true;
  }
}
