package dev.localllm.harness.adapter.anthropic.dto;

import java.util.List;

/**
 * A Claude answer with thinking, kept as the provider state of its assistant message.
 *
 * @param version format version of this record
 * @param prefix digest of the {@code system}, {@code tools} and messages the answer was produced
 *     after; its thinking is sent back only while the request before it is still the same
 * @param blocks content blocks of the answer in the order the API returned them
 */
public record StoredTurn(int version, String prefix, List<StoredBlock> blocks) {
}
