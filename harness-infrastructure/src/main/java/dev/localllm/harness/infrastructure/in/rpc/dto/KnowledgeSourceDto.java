package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * A source of a knowledge collection.
 *
 * @param kind {@code folder}, {@code file}, {@code session} or {@code imported}
 * @param location absolute path, session id or name in the imported bundle
 */
public record KnowledgeSourceDto(
    String kind,
    String location) {
}
