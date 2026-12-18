package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * A skill.
 *
 * @param name name, also the command {@code /<name>}
 * @param description when to use it
 * @param source {@code global} or {@code project}
 * @param path folder of the skill
 */
public record SkillDto(String name, String description, String source, String path) {
}
