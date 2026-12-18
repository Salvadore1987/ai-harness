package dev.localllm.harness.application.model;

import java.nio.file.Path;

/**
 * A skill as listed in the system prompt.
 *
 * @param name name from the frontmatter, {@code [a-z0-9-]{1,64}}
 * @param description when to use the skill
 * @param source global or project
 * @param directory absolute folder of the skill with its {@code SKILL.md}
 */
public record SkillDescriptor(String name, String description, SkillSource source,
    Path directory) {
}
