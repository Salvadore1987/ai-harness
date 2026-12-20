package dev.localllm.harness.application.port.out;

import java.nio.file.Path;

import dev.localllm.harness.application.model.PermissionRule;
import dev.localllm.harness.application.model.PermissionRules;

/**
 * Permission settings of a project.
 */
public interface PermissionSettingsPort {

  /**
   * Reads the rules of a project.
   *
   * @param workingDirectory directory of the project
   * @return the rules; {@link PermissionRules#NONE} if there are none or they cannot be read,
   *     which the adapter reports to the user
   */
  PermissionRules load(Path workingDirectory);

  /**
   * Adds a rule to {@code allow}. A failure is reported to the user and not thrown: the call that
   * was allowed still runs.
   *
   * @param workingDirectory directory of the project
   * @param rule the new rule
   */
  void allow(Path workingDirectory, PermissionRule rule);
}
