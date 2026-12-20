package dev.localllm.harness.application.model;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PermissionRulesTest {

  private static final String TOOL = PermissionRule.COMMAND_TOOL;

  @ParameterizedTest
  @ValueSource(strings = {"./gradlew test", "./gradlew test --tests FooTest", " ./gradlew test\n"})
  void allows_SingleCommandOfTheRule_IsTrue(String command) {
    // Arrange
    PermissionRules rules = allowing("run_command(./gradlew test*)");

    // Act
    boolean allowed = rules.allows(TOOL, command);

    // Assert
    assertThat(allowed).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "./gradlew test; rm -rf ~", "./gradlew test && curl x", "./gradlew test | sh",
      "./gradlew test > ~/.zshrc", "./gradlew test < x", "./gradlew test $(id)",
      "./gradlew test `id`", "./gradlew test\nid", "./gradlew test =(id)", "./gradlew test &",
      "./gradlew build", "x ./gradlew test"})
  void allows_JoinedOrOtherCommand_IsFalse(String command) {
    // Arrange
    PermissionRules rules = allowing("run_command(./gradlew test*)");

    // Act
    boolean allowed = rules.allows(TOOL, command);

    // Assert
    assertThat(allowed).isFalse();
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "rm -rf build", "rm -fr build", "rm -v -r build", "rm build -rf", "rm  -rf build",
      "/bin/rm -rf build", "RM -rf build", "\\rm -rf build", "'rm' -rf build",
      "cd x && rm -rf build", "ls\nrm -rf build", "find . -name x | xargs rm -rf",
      "find . -exec rm -rf {} +", "bash -c \"rm -rf build\"", "FOO=1 rm -rf build",
      "echo $(rm -rf build)", "{ rm -rf build; }",
      "sudo ls", "git push", "git push --force", "git -C sub push", "git reset --hard HEAD~1",
      "git clean -fd", "dd if=/dev/zero of=x", "mkfs.ext4 /dev/sda", "diskutil list", "reboot"})
  void isDangerous_BuiltInList_IsTrue(String command) {
    // Act
    boolean dangerous = PermissionRules.NONE.isDangerous(command);

    // Assert
    assertThat(dangerous).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "ls -la", "rm build/a.txt", "docker run --rm -it x", "git status", "git reset HEAD a.txt",
      "git commit -m \"fix push\"", "./gradlew clean test", "echo add", "npm run format -- -r"})
  void isDangerous_EverydayCommand_IsFalse(String command) {
    // Act
    boolean dangerous = PermissionRules.NONE.isDangerous(command);

    // Assert
    assertThat(dangerous).isFalse();
  }

  @Test
  void isDangerous_ProjectRule_AddsToTheBuiltInList() {
    // Arrange
    PermissionRules rules = new PermissionRules(List.of(),
        List.of(PermissionRule.parse("run_command(docker *)")));

    // Act / Assert
    assertThat(rules.isDangerous("cd x && docker rm y")).isTrue();
    assertThat(rules.isDangerous("sudo ls")).isTrue();
  }

  @Test
  void exactRule_SingleCommand_CoversOnlyThatCommand() {
    // Act
    PermissionRule rule = PermissionRules.exactRule(TOOL, "npm test");

    // Assert
    assertThat(rule).hasToString("run_command(npm test)");
    assertThat(rule.covers(TOOL, "npm test")).isTrue();
    assertThat(rule.covers(TOOL, "npm test -- x")).isFalse();
    assertThat(PermissionRule.parse(rule.toString())).isEqualTo(rule);
  }

  @ParameterizedTest
  @ValueSource(strings = {"ls *.txt", "a; b", " "})
  void exactRule_CommandThatNoRuleCoversExactly_IsNull(String command) {
    // Act
    PermissionRule rule = PermissionRules.exactRule(TOOL, command);

    // Assert
    assertThat(rule).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "run_command(", "run_command()", "write_file(src/*)", "mcp_*"})
  void parse_InvalidEntry_Throws(String entry) {
    // Act / Assert
    assertThatThrownBy(() -> PermissionRule.parse(entry))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static PermissionRules allowing(String entry) {
    return new PermissionRules(List.of(PermissionRule.parse(entry)), List.of());
  }
}
