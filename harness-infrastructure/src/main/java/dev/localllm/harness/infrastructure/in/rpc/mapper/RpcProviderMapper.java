package dev.localllm.harness.infrastructure.in.rpc.mapper;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.command.DeleteProviderCommand;
import dev.localllm.harness.application.dto.command.ProviderDraft;
import dev.localllm.harness.application.dto.command.SaveProviderCommand;
import dev.localllm.harness.application.dto.command.TestProviderCommand;
import dev.localllm.harness.application.dto.query.ListProviderDefinitionsCriteria;
import dev.localllm.harness.application.dto.query.ListProviderPresetsCriteria;
import dev.localllm.harness.application.dto.result.DeletedProviderResult;
import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.dto.result.ProviderModelResult;
import dev.localllm.harness.application.dto.result.ProviderOverridesResult;
import dev.localllm.harness.application.dto.result.ProviderPresetResult;
import dev.localllm.harness.application.dto.result.ProviderTestResult;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException.Problem;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderOptionType;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocol;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocolException;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderChangedParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderDefinitionDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderDefinitionListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderDeleteResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderDraftDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderModelDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderOverridesDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderPresetDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderPresetListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderTestResultDto;

/**
 * Converts the provider configuration between the protocol records and the use cases.
 *
 * <p>The key goes only one way: from {@link ProviderDraftDto#apiKey()} into the draft. Results
 * carry {@code hasKey} and {@code keyHint} only.
 */
@Mapper
public interface RpcProviderMapper {

  /** Action of {@code provider.changed} for a saved provider. */
  String SAVED = "saved";

  /** Action of {@code provider.changed} for a removed provider. */
  String DELETED = "deleted";

  /**
   * Converts a configuration.
   *
   * @param definition configuration
   * @return protocol record
   */
  ProviderDefinitionDto toDefinitionDto(ProviderDefinitionResult definition);

  /**
   * Converts the configurations.
   *
   * @param definitions configurations
   * @return protocol records
   */
  List<ProviderDefinitionDto> toDefinitionDtos(List<ProviderDefinitionResult> definitions);

  /**
   * Builds the result of {@code provider.definitions.list}.
   *
   * @param definitions configurations
   * @return protocol record
   */
  default ProviderDefinitionListResult toDefinitionListResult(
      List<ProviderDefinitionResult> definitions) {
    return new ProviderDefinitionListResult(toDefinitionDtos(definitions));
  }

  /**
   * Converts the values the user set.
   *
   * @param overrides own values
   * @return protocol record
   */
  ProviderOverridesDto toOverridesDto(ProviderOverridesResult overrides);

  /**
   * Converts a model.
   *
   * @param model model of a configuration or preset
   * @return protocol record
   */
  ProviderModelDto toModelDto(ProviderModelResult model);

  /**
   * Converts a preset.
   *
   * @param preset preset
   * @return protocol record
   */
  ProviderPresetDto toPresetDto(ProviderPresetResult preset);

  /**
   * Converts the presets.
   *
   * @param presets presets
   * @return protocol records
   */
  List<ProviderPresetDto> toPresetDtos(List<ProviderPresetResult> presets);

  /**
   * Builds the result of {@code provider.presets.list}.
   *
   * @param presets presets
   * @return protocol record
   */
  default ProviderPresetListResult toPresetListResult(List<ProviderPresetResult> presets) {
    return new ProviderPresetListResult(toPresetDtos(presets));
  }

  /**
   * Converts the result of a try.
   *
   * @param result the provider works
   * @return protocol record
   */
  ProviderTestResultDto toTestResultDto(ProviderTestResult result);

  /**
   * Converts the result of a removal.
   *
   * @param result removed provider
   * @return protocol record
   */
  ProviderDeleteResult toDeleteResult(DeletedProviderResult result);

  /**
   * Builds the params of {@code provider.changed}.
   *
   * @param provider provider saved or removed
   * @param action {@link #SAVED} or {@link #DELETED}
   * @return protocol record
   */
  @Mapping(target = "provider", source = "provider")
  @Mapping(target = "action", source = "action")
  ProviderChangedParams toChangedParams(ProviderId provider, String action);

  /**
   * Builds the command that removes a provider.
   *
   * @param provider provider to remove
   * @param activeProvider provider of the conversation, which stays
   * @return command
   */
  @Mapping(target = "provider", source = "provider")
  @Mapping(target = "activeProvider", source = "activeProvider")
  DeleteProviderCommand toDeleteCommand(ProviderId provider, ProviderId activeProvider);

  /**
   * Builds the query of the configurations.
   *
   * @param kind wire name of a protocol; {@code null} for all
   * @return criteria
   */
  default ListProviderDefinitionsCriteria toDefinitionsCriteria(@Nullable String kind) {
    return new ListProviderDefinitionsCriteria(kind == null ? null : toKind(kind));
  }

  /**
   * Builds the query of the presets.
   *
   * @param kind wire name of a protocol; {@code null} for all
   * @return criteria
   */
  default ListProviderPresetsCriteria toPresetsCriteria(@Nullable String kind) {
    return new ListProviderPresetsCriteria(kind == null ? null : toKind(kind));
  }

  /**
   * Builds the command of {@code provider.save}.
   *
   * @param mode {@code create} or {@code update}
   * @param draft the configuration as sent
   * @return command
   */
  default SaveProviderCommand toSaveCommand(@Nullable String mode, ProviderDraftDto draft) {
    String wanted = RpcParams.required(mode, "mode").toLowerCase(Locale.ROOT);
    SaveProviderCommand.Mode saveMode = switch (wanted) {
      case "create" -> SaveProviderCommand.Mode.CREATE;
      case "update" -> SaveProviderCommand.Mode.UPDATE;
      default -> throw new RpcProtocolException(RpcProtocol.INVALID_PARAMS,
          "Неверный mode: " + mode + ", ожидается create или update", null);
    };
    return new SaveProviderCommand(saveMode, toDraft(draft));
  }

  /**
   * Builds the command of {@code provider.test}.
   *
   * @param draft the configuration as sent
   * @return command
   */
  default TestProviderCommand toTestCommand(ProviderDraftDto draft) {
    return new TestProviderCommand(toDraft(draft));
  }

  /**
   * Converts the draft as sent; an empty key keeps the stored one.
   *
   * @param draft protocol record
   * @return draft of the use cases
   */
  default ProviderDraft toDraft(ProviderDraftDto draft) {
    String apiKey = draft.apiKey();
    return new ProviderDraft(toProviderId(RpcParams.required(draft.provider(), "provider")),
        RpcParams.required(draft.preset(), "preset"), draft.displayName(),
        draft.baseUrl() == null || draft.baseUrl().isBlank() ? null : toUri(draft.baseUrl()),
        draft.defaultModel() == null || draft.defaultModel().isBlank()
            ? null
            : draft.defaultModel(),
        toModels(Objects.requireNonNullElse(draft.models(), List.of())),
        Objects.requireNonNullElse(draft.headers(), Map.of()), draft.fallbackContextLength(),
        draft.options(), apiKey == null || apiKey.isBlank() ? null : Secret.of(apiKey.strip()));
  }

  /**
   * Converts a model as sent.
   *
   * @param model protocol record
   * @return model of a draft
   */
  ProviderModel toModel(ProviderModelDto model);

  /**
   * Converts the models as sent.
   *
   * @param models protocol records
   * @return models of a draft
   */
  List<ProviderModel> toModels(List<ProviderModelDto> models);

  /**
   * Reads a provider id.
   *
   * @param text id as sent
   * @return provider id
   * @throws RpcProtocolException if it is not a valid id
   */
  default ProviderId toProviderId(String text) {
    try {
      return ProviderId.of(text);
    } catch (IllegalArgumentException e) {
      throw new RpcProtocolException(
          RpcProtocol.INVALID_PARAMS, "Неверный id провайдера: " + text, null);
    }
  }

  /**
   * Reads a protocol of providers.
   *
   * @param text {@code ollama}, {@code anthropic} or {@code openai-compatible}
   * @return protocol
   * @throws RpcProtocolException for another value
   */
  default ProviderKind toKind(String text) {
    try {
      return ProviderKind.valueOf(text.strip().toUpperCase(Locale.ROOT).replace('-', '_'));
    } catch (IllegalArgumentException e) {
      throw new RpcProtocolException(
          RpcProtocol.INVALID_PARAMS, "Неизвестный вид провайдера: " + text, null);
    }
  }

  /**
   * Wire name of a provider.
   *
   * @param provider provider
   * @return id
   */
  default String toWireName(ProviderId provider) {
    return provider.value();
  }

  /**
   * Wire name of a protocol of providers.
   *
   * @param kind protocol
   * @return {@code ollama}, {@code anthropic}, {@code openai-compatible} or {@code claude-code}
   */
  default String toWireName(ProviderKind kind) {
    return kind.name().toLowerCase(Locale.ROOT).replace('_', '-');
  }

  /**
   * Wire name of the type of an option.
   *
   * @param type type of the option
   * @return {@code text}, {@code choice} or {@code positive-integer}
   */
  default String toWireName(ProviderOptionType type) {
    return type.name().toLowerCase(Locale.ROOT).replace('_', '-');
  }

  /**
   * Wire name of the source of a configuration.
   *
   * @param source source
   * @return {@code stored} or {@code environment}
   */
  default String toWireName(ProviderSource source) {
    return source.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Writes an address.
   *
   * @param uri address; {@code null} for none
   * @return text of the address; {@code null} for none
   */
  default @Nullable String toText(@Nullable URI uri) {
    return uri == null ? null : uri.toString();
  }

  /**
   * Reads an address; one that is not a URI fails as an invalid address of the provider.
   *
   * @param text address as sent
   * @return address
   */
  default URI toUri(String text) {
    try {
      return new URI(text.strip());
    } catch (URISyntaxException e) {
      throw new InvalidProviderDefinitionException(Problem.BASE_URL, "not an address: " + text);
    }
  }
}
