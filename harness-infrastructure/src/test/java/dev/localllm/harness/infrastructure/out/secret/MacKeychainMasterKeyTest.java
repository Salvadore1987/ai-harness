package dev.localllm.harness.infrastructure.out.secret;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MacKeychainMasterKeyTest {

  private static final byte[] KEY = new byte[] {1, 2, 3, 4, 5, 6, 7, 8};
  private static final String ENCODED = Base64.getEncoder().encodeToString(KEY);

  @Test
  void load_NoItem_ReturnsNothing() {
    // Arrange
    FakeSecurity security = new FakeSecurity();

    // Act
    Optional<byte[]> key = new MacKeychainMasterKey(security).load();

    // Assert
    assertThat(key).isEmpty();
    assertThat(security.commands.getFirst()).containsExactly("/usr/bin/security",
        "find-generic-password", "-s", "dev.localllm.harness", "-a", "vault-master-key", "-w");
  }

  @Test
  void load_StoredItem_DecodesIt() {
    // Arrange
    FakeSecurity security = new FakeSecurity();
    security.stored = ENCODED;

    // Act & Assert
    assertThat(new MacKeychainMasterKey(security).load()).hasValueSatisfying(
        key -> assertThat(key).isEqualTo(KEY));
  }

  @Test
  void load_KeychainError_Fails() {
    // Arrange
    MacKeychainMasterKey source = new MacKeychainMasterKey(
        (command, input) -> new CommandRunner.Result(51, "", "User interaction is not allowed."));

    // Act & Assert
    assertThatThrownBy(source::load)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("User interaction is not allowed.");
  }

  @Test
  void store_AnyKey_PassesItThroughStandardInputOnly() {
    // Arrange
    FakeSecurity security = new FakeSecurity();

    // Act
    new MacKeychainMasterKey(security).store(KEY);

    // Assert
    assertThat(security.commands.getFirst()).containsExactly("/usr/bin/security", "-i");
    assertThat(security.commands)
        .allSatisfy(command -> assertThat(command).doesNotContain(ENCODED));
    assertThat(security.inputs.getFirst()).startsWith("add-generic-password -U ")
        .contains("-w " + ENCODED);
    assertThat(security.stored).isEqualTo(ENCODED);
  }

  @Test
  void store_KeyNotReadBack_Fails() {
    // Arrange
    FakeSecurity security = new FakeSecurity();
    security.ignoreWrites = true;
    MacKeychainMasterKey source = new MacKeychainMasterKey(security);

    // Act & Assert
    assertThatThrownBy(() -> source.store(KEY)).isInstanceOf(IllegalStateException.class);
  }

  /** Runs against the login Keychain of a Mac; the item is removed afterwards. */
  @Test
  @EnabledIfEnvironmentVariable(named = "HARNESS_KEYCHAIN_TEST", matches = "true")
  void storeAndLoad_RealKeychain_ReturnsTheSameKey() {
    // Arrange
    String service = "dev.localllm.harness.test-" + UUID.randomUUID();
    ProcessCommandRunner runner = new ProcessCommandRunner();
    MacKeychainMasterKey source = new MacKeychainMasterKey(runner, service);
    try {
      // Act
      source.store(KEY);
      Optional<byte[]> loaded = source.load();

      // Assert
      assertThat(loaded).hasValueSatisfying(key -> assertThat(key).isEqualTo(KEY));
    } finally {
      runner.run(List.of(MacKeychainMasterKey.SECURITY, "delete-generic-password", "-s", service,
          "-a", MacKeychainMasterKey.ACCOUNT), "");
    }
  }

  /** Answers like {@code security} with one generic password. */
  private static final class FakeSecurity implements CommandRunner {

    private final List<List<String>> commands = new ArrayList<>();
    private final List<String> inputs = new ArrayList<>();
    private @Nullable String stored;
    private boolean ignoreWrites;

    @Override
    public Result run(List<String> command, String input) {
      commands.add(command);
      inputs.add(input);
      if (command.contains("-i")) {
        if (!ignoreWrites) {
          stored = input.substring(input.indexOf("-w ") + 3).strip();
        }
        return new Result(0, "", "");
      }
      return stored == null
          ? new Result(MacKeychainMasterKey.ITEM_NOT_FOUND, "",
              "The specified item could not be found in the keychain.")
          : new Result(0, stored + "\n", "");
    }
  }
}
