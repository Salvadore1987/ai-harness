package dev.localllm.harness.infrastructure.in.rpc.mapper;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.NullValueCheckStrategy;

import dev.localllm.harness.application.dto.query.ListProvidersCriteria;
import dev.localllm.harness.application.dto.result.ProviderResult;
import dev.localllm.harness.application.dto.result.ProviderSummaryResult;
import dev.localllm.harness.application.model.LlmProvider;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.infrastructure.in.rpc.dto.InitializeResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderSummaryDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionStateDto;
import dev.localllm.harness.infrastructure.in.shared.SessionMode;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Converts between the protocol records and the application commands, queries and results.
 *
 * <p>Enumerations go over the wire in lower case: {@code ollama}, {@code agent}.
 */
@Mapper(nullValueCheckStrategy = NullValueCheckStrategy.ALWAYS)
public interface RpcMapper {

  /**
   * Builds the query for the provider list.
   *
   * @param activeProvider provider to mark as active
   * @return criteria
   */
  @Mapping(target = "activeProvider", source = "activeProvider")
  ListProvidersCriteria toListProvidersCriteria(LlmProvider activeProvider);

  /**
   * Takes the provider and its default model from a summary.
   *
   * @param summary provider summary
   * @return selected provider
   */
  ProviderResult toProviderResult(ProviderSummaryResult summary);

  /**
   * Converts a provider summary.
   *
   * @param summary provider summary
   * @return protocol record
   */
  ProviderSummaryDto toProviderSummaryDto(ProviderSummaryResult summary);

  /**
   * Converts the conversation state.
   *
   * @param state conversation state
   * @return protocol record
   */
  @Mapping(target = "cwd", source = "workingDirectory")
  SessionStateDto toSessionStateDto(SessionState state);

  /**
   * Builds the result of {@code initialize}.
   *
   * @param protocolVersion protocol version of the harness
   * @param harnessVersion version of the harness
   * @param providers providers with their availability
   * @param state conversation state
   * @return protocol record
   */
  @Mapping(target = "protocolVersion", source = "protocolVersion")
  @Mapping(target = "harnessVersion", source = "harnessVersion")
  @Mapping(target = "providers", source = "providers")
  @Mapping(target = "state", source = "state")
  InitializeResult toInitializeResult(String protocolVersion, String harnessVersion,
      List<ProviderSummaryResult> providers, SessionState state);

  /**
   * Wire name of a provider.
   *
   * @param provider provider
   * @return lower-case name
   */
  default String toWireName(LlmProvider provider) {
    return provider.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Wire name of a mode.
   *
   * @param mode mode
   * @return lower-case name
   */
  default String toWireName(SessionMode mode) {
    return mode.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Session id as text.
   *
   * @param sessionId session id
   * @return UUID text
   */
  default String toText(SessionId sessionId) {
    return sessionId.value().toString();
  }

  /**
   * Path as text.
   *
   * @param path path
   * @return path text
   */
  default String toText(Path path) {
    return path.toString();
  }
}
