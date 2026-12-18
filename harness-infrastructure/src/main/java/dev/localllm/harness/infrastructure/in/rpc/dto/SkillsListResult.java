package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code skills.list}.
 *
 * @param skills skills sorted by name; a project skill replaces a global one with its name
 */
public record SkillsListResult(List<SkillDto> skills) {
}
