package dev.localllm.harness.infrastructure.out.skills;

import org.jspecify.annotations.Nullable;

/**
 * A parsed {@code SKILL.md}.
 *
 * @param name {@code name} of the frontmatter, if it is a string
 * @param description {@code description} of the frontmatter, if it is a string
 * @param body text after the frontmatter
 */
public record SkillFile(@Nullable String name, @Nullable String description, String body) {
}
