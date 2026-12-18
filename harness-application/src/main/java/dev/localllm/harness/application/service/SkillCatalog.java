package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.exception.SkillNotFoundException;
import dev.localllm.harness.application.model.Skill;
import dev.localllm.harness.application.model.SkillDescriptor;
import dev.localllm.harness.application.port.out.ProjectDirectoryPort;
import dev.localllm.harness.application.port.out.SkillCatalogPort;

/**
 * Skills a session sees: the global ones, and in a project also those of the project. A chat
 * has no project, so it sees the global skills only.
 */
public class SkillCatalog {

  private final SkillCatalogPort skillCatalogPort;
  private final ProjectDirectoryPort projectDirectoryPort;

  /**
   * Creates the catalog.
   *
   * @param skillCatalogPort skill folders
   * @param projectDirectoryPort tells the project of a working directory
   */
  public SkillCatalog(SkillCatalogPort skillCatalogPort,
      ProjectDirectoryPort projectDirectoryPort) {
    this.skillCatalogPort = skillCatalogPort;
    this.projectDirectoryPort = projectDirectoryPort;
  }

  /**
   * Lists the skills of a session.
   *
   * @param workingDirectory directory of the session; {@code null} for the global skills
   * @return skills sorted by name
   */
  public List<SkillDescriptor> visible(@Nullable Path workingDirectory) {
    return skillCatalogPort.list(project(workingDirectory));
  }

  /**
   * Loads a skill of a session.
   *
   * @param workingDirectory directory of the session
   * @param name skill name, with or without a leading slash
   * @return the skill
   * @throws SkillNotFoundException if the session sees no skill with this name
   */
  public Skill load(Path workingDirectory, String name) {
    String bare = name.strip().startsWith("/") ? name.strip().substring(1) : name.strip();
    return skillCatalogPort.load(bare, project(workingDirectory))
        .orElseThrow(() -> new SkillNotFoundException(bare));
  }

  private @Nullable Path project(@Nullable Path workingDirectory) {
    return workingDirectory == null
        ? null : projectDirectoryPort.project(workingDirectory).orElse(null);
  }
}
