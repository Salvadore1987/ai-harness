package dev.localllm.harness.adapter.openai.preset;

import java.util.List;
import java.util.Locale;

import dev.localllm.harness.application.model.ProviderPreset;

/**
 * A preset of an OpenAI-compatible API with the deviations of that API from the protocol, which
 * the core does not need to know.
 *
 * @param preset the preset as the core sees it
 * @param replaysReasoning whether the API needs the reasoning of earlier answers back as
 *     {@code reasoning_content} of the assistant messages; DeepSeek and Kimi refuse a request
 *     with tools without it
 * @param streamUsage whether the API accepts {@code stream_options.include_usage}
 * @param reasoningEfforts values of {@code reasoning_effort} the API accepts, lowest first; empty
 *     if any value is passed through
 */
public record OpenAiPreset(
    ProviderPreset preset,
    boolean replaysReasoning,
    boolean streamUsage,
    List<String> reasoningEfforts) {

  /** Known values of {@code reasoning_effort}, lowest first. */
  private static final List<String> EFFORT_ORDER =
      List.of("none", "minimal", "low", "medium", "high", "xhigh", "max");

  /**
   * Makes the effort list immutable.
   *
   * @param preset preset of the core
   * @param replaysReasoning whether reasoning goes back to the API
   * @param streamUsage whether usage is requested in the stream
   * @param reasoningEfforts accepted efforts
   */
  public OpenAiPreset {
    reasoningEfforts = List.copyOf(reasoningEfforts);
  }

  /**
   * Id of the preset.
   *
   * @return preset id
   */
  public String id() {
    return preset.id();
  }

  /**
   * The effort to send for the configured one: the same if the API accepts it, otherwise the
   * nearest higher value it accepts, otherwise the highest lower one.
   *
   * @param configured effort of the settings, such as {@code medium}
   * @return effort the API accepts
   */
  public String effortFor(String configured) {
    String wanted = configured.toLowerCase(Locale.ROOT);
    if (reasoningEfforts.isEmpty() || reasoningEfforts.contains(wanted)) {
      return wanted;
    }
    int rank = EFFORT_ORDER.indexOf(wanted);
    return reasoningEfforts.stream()
        .filter(effort -> EFFORT_ORDER.indexOf(effort) > rank)
        .findFirst()
        .orElse(reasoningEfforts.get(reasoningEfforts.size() - 1));
  }
}
