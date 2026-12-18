package dev.localllm.harness.application.dto.result;

/**
 * The user message of a turn that calls a skill.
 *
 * @param text the call followed by the instructions of the skill
 */
public record ExpandedSkillResult(String text) {
}
