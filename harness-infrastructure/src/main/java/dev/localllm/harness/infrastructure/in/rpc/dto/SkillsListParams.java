package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code skills.list}.
 *
 * @param cwd directory of a session; {@code null} for the global skills only
 */
public record SkillsListParams(@Nullable String cwd) {
}
