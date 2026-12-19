package dev.localllm.harness.adapter.claudecode.config;

import java.time.Duration;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Settings {@code harness.claude-code.*} shared by every Claude Code provider; what differs
 * between providers is in their options, see {@link ClaudeCodeOptions}.
 *
 * @param startupTimeout how long a new {@code claude} process may take to connect the MCP server
 *     of the harness before the turn fails
 * @param commandTimeout how long {@code claude --version} and the lookup of {@code claude} in the
 *     login shell may take
 * @param recheckAfter how long a provider whose {@code claude} was not found stays unavailable
 *     before it is looked up again
 * @param fallbackContextLength context window of a model the configuration of the provider does
 *     not know, until Claude Code reports the real one with the first turn
 */
@ConfigurationProperties("harness.claude-code")
@Validated
public record ClaudeCodeProperties(
    @NotNull @DurationMin(millis = 1) Duration startupTimeout,
    @NotNull @DurationMin(millis = 1) Duration commandTimeout,
    @NotNull @DurationMin(millis = 0) Duration recheckAfter,
    @Min(1024) int fallbackContextLength) {
}
