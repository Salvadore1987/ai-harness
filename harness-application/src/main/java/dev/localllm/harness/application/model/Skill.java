package dev.localllm.harness.application.model;

import java.util.List;

/**
 * A loaded skill.
 *
 * @param descriptor name, description, source and folder
 * @param body instructions: {@code SKILL.md} without the frontmatter
 * @param files other files of the folder, relative to it, sorted
 */
public record Skill(SkillDescriptor descriptor, String body, List<String> files) {

  /**
   * Makes the file list immutable.
   *
   * @param descriptor name, description, source and folder
   * @param body instructions
   * @param files other files of the folder
   */
  public Skill {
    files = List.copyOf(files);
  }
}
