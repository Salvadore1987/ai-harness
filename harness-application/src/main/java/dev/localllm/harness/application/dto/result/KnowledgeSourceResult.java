package dev.localllm.harness.application.dto.result;

import dev.localllm.harness.application.model.KnowledgeSourceKind;

/**
 * A source of a collection.
 *
 * @param kind folder, file or session
 * @param location absolute path or session id
 */
public record KnowledgeSourceResult(KnowledgeSourceKind kind, String location) {
}
