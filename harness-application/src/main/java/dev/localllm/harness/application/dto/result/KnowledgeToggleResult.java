package dev.localllm.harness.application.dto.result;

/**
 * The knowledge base switch of a session after a change.
 *
 * @param enabled whether the session searches the knowledge base
 */
public record KnowledgeToggleResult(boolean enabled) {
}
