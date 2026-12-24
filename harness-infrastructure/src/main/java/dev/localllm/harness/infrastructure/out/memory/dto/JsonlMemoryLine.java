package dev.localllm.harness.infrastructure.out.memory.dto;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * One line of {@code memory.jsonl}: an entry as it is now, or a tombstone of a removed one.
 * The last line of an id wins.
 *
 * @param id UUIDv7 of the entry
 * @param scope {@code GLOBAL} or {@code PROJECT}; absent in a tombstone
 * @param cwd project directory of a project entry
 * @param text the fact; absent in a tombstone
 * @param createdAt when the entry was saved; absent in a tombstone
 * @param updatedAt when its text last changed; absent in a tombstone
 * @param deleted {@code true} in a tombstone
 * @param agent agent whose own memory it belongs to; absent for the shared one
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record JsonlMemoryLine(
    String id,
    @Nullable String scope,
    @Nullable String cwd,
    @Nullable String text,
    @Nullable Instant createdAt,
    @Nullable Instant updatedAt,
    @Nullable Boolean deleted,
    @Nullable String agent) {
}
