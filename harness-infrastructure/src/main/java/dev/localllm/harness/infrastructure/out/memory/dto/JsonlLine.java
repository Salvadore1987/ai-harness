package dev.localllm.harness.infrastructure.out.memory.dto;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * One line of a session file; {@code type} tells which fields are set.
 *
 * <ul>
 *   <li>{@code meta} — {@code sessionId}, {@code cwd}, {@code provider}, {@code model},
 *       {@code title}; files written before providers have no {@code provider}, the record of an
 *       agent also has {@code callId}</li>
 *   <li>{@code message} — {@code role}, {@code content}; an assistant message may carry
 *       {@code toolCalls} and {@code providerState}, a {@code TOOL_RESULT} message carries
 *       {@code callId} and {@code toolName}</li>
 *   <li>{@code compaction} — {@code summary} and {@code replacedCount}, the number of leading
 *       messages it replaces</li>
 *   <li>{@code thinking} — {@code content} with the reasoning of a turn</li>
 * </ul>
 *
 * @param type line type
 * @param sessionId session identifier
 * @param cwd working directory of the session
 * @param provider LLM provider of the session, for example {@code OLLAMA}
 * @param model model of the first turn
 * @param title beginning of the first user message
 * @param role message role: {@code SYSTEM}, {@code USER}, {@code ASSISTANT} or
 *     {@code TOOL_RESULT}
 * @param content message or reasoning text
 * @param toolCalls tool calls requested by an assistant message
 * @param callId tool call answered by a {@code TOOL_RESULT} message, or the call that started
 *     the agent of a record
 * @param toolName tool of the answered call
 * @param summary compaction summary, empty if messages were dropped without one
 * @param replacedCount number of leading messages replaced by the compaction
 * @param providerState provider data of an assistant message; files written before it have none
 * @param memoryEnabled memory switch of a settings line
 * @param knowledgeEnabled knowledge base switch of a settings line
 * @param agentAutostart autostart switch of the agents of a settings line
 * @param createdAt time the line was written
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record JsonlLine(
    String type,
    @Nullable String sessionId,
    @Nullable String cwd,
    @Nullable String provider,
    @Nullable String model,
    @Nullable String title,
    @Nullable String role,
    @Nullable String content,
    @Nullable List<JsonlToolCall> toolCalls,
    @Nullable String callId,
    @Nullable String toolName,
    @Nullable String summary,
    @Nullable Integer replacedCount,
    @Nullable JsonlProviderState providerState,
    @Nullable Boolean memoryEnabled,
    @Nullable Boolean knowledgeEnabled,
    @Nullable Boolean agentAutostart,
    @Nullable Boolean toolError,
    Instant createdAt) {

  /** Type of the session metadata line. */
  public static final String META = "meta";
  /** Type of a conversation message line. */
  public static final String MESSAGE = "message";
  /** Type of a compaction line. */
  public static final String COMPACTION = "compaction";
  /** Role of a tool result message; Spring AI calls it {@code TOOL}. */
  public static final String TOOL_RESULT_ROLE = "TOOL_RESULT";
  /** Type of a reasoning line. */
  public static final String THINKING = "thinking";
  /** Type of a line with the switches of the session. */
  public static final String SETTINGS = "settings";
}
