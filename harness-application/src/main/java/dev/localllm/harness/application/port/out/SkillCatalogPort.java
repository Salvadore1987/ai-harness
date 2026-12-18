package dev.localllm.harness.application.port.out;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.Skill;
import dev.localllm.harness.application.model.SkillDescriptor;

/**
 * Skills of the global folder and of a project; a project skill wins over a global one with the
 * same name. Skills that cannot be read are skipped.
 */
public interface SkillCatalogPort {

  /**
   * Lists the skills.
   *
   * @param project project directory, or {@code null} for the global skills only
   * @return skills sorted by name
   */
  List<SkillDescriptor> list(@Nullable Path project);

  /**
   * Loads one skill.
   *
   * @param name skill name
   * @param project project directory, or {@code null} for the global skills only
   * @return the skill, or empty if there is none with this name
   */
  Optional<Skill> load(String name, @Nullable Path project);
}
