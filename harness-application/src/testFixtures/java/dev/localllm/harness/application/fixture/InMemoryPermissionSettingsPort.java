package dev.localllm.harness.application.fixture;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import dev.localllm.harness.application.model.PermissionRule;
import dev.localllm.harness.application.model.PermissionRules;
import dev.localllm.harness.application.port.out.PermissionSettingsPort;

/**
 * Rules of one project, kept in memory.
 */
public final class InMemoryPermissionSettingsPort implements PermissionSettingsPort {

  private final List<PermissionRule> allow = new ArrayList<>();
  private final List<PermissionRule> ask = new ArrayList<>();

  /**
   * Adds {@code allow} entries.
   *
   * @param entries entries as they are written in the settings
   * @return this fake
   */
  public InMemoryPermissionSettingsPort withAllow(String... entries) {
    Arrays.stream(entries).map(PermissionRule::parse).forEach(allow::add);
    return this;
  }

  /**
   * Adds {@code ask} entries.
   *
   * @param entries entries as they are written in the settings
   * @return this fake
   */
  public InMemoryPermissionSettingsPort withAsk(String... entries) {
    Arrays.stream(entries).map(PermissionRule::parse).forEach(ask::add);
    return this;
  }

  @Override
  public PermissionRules load(Path workingDirectory) {
    return new PermissionRules(allow, ask);
  }

  @Override
  public void allow(Path workingDirectory, PermissionRule rule) {
    allow.add(rule);
  }
}
