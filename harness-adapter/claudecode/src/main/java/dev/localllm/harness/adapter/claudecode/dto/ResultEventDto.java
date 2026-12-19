package dev.localllm.harness.adapter.claudecode.dto;

import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The {@code result} event that ends every turn.
 *
 * <p>{@link #isError()} decides first: an API error arrives with subtype {@code success}.
 *
 * @param subtype {@code success}, {@code error_during_execution}, {@code error_max_turns}, …
 * @param isError whether the turn failed or was interrupted
 * @param result text of the last answer, or the error text; {@code null} after an interruption
 * @param terminalReason {@code completed}, {@code aborted_streaming}, {@code aborted_tools},
 *     {@code api_error}, …
 * @param apiErrorStatus HTTP status of a failed API request
 * @param durationMs wall-clock duration of the turn
 * @param sessionId Claude Code session the turn belongs to
 * @param totalCostUsd cost of the session so far
 * @param usage token counters of the turn
 * @param modelUsage usage of the session per model
 * @param permissionDenials calls refused by the permission mode
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ResultEventDto(
    @JsonProperty("subtype") String subtype,
    @JsonProperty("is_error") boolean isError,
    @JsonProperty("result") @Nullable String result,
    @JsonProperty("terminal_reason") @Nullable String terminalReason,
    @JsonProperty("api_error_status") @Nullable Integer apiErrorStatus,
    @JsonProperty("duration_ms") long durationMs,
    @JsonProperty("session_id") String sessionId,
    @JsonProperty("total_cost_usd") double totalCostUsd,
    @JsonProperty("usage") @Nullable UsageDto usage,
    @JsonProperty("modelUsage") @Nullable Map<String, ModelUsageDto> modelUsage,
    @JsonProperty("permission_denials") @Nullable List<Object> permissionDenials) {
}
