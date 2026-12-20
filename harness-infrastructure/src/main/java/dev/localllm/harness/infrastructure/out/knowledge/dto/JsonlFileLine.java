package dev.localllm.harness.infrastructure.out.knowledge.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * One line of {@code files.jsonl}: an indexed document, or a tombstone of a removed one. The
 * last line of a path wins.
 *
 * @param path document path
 * @param sha256 hash of the indexed content; absent in a tombstone
 * @param ordinals rows of its chunks; absent in a tombstone
 * @param deleted {@code true} in a tombstone
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record JsonlFileLine(
    String path,
    @Nullable String sha256,
    @Nullable List<Integer> ordinals,
    @Nullable Boolean deleted) {
}
