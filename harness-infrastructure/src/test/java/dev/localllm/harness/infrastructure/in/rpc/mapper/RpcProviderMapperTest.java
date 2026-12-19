package dev.localllm.harness.infrastructure.in.rpc.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.ProviderDraft;
import dev.localllm.harness.application.dto.command.SaveProviderCommand;
import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.dto.result.ProviderModelResult;
import dev.localllm.harness.application.dto.result.ProviderOverridesResult;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderPresetDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderOptionDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderOptionChoiceDto;
import dev.localllm.harness.application.model.ProviderOptionType;
import dev.localllm.harness.application.dto.result.ProviderPresetResult;
import dev.localllm.harness.application.dto.result.ProviderOptionResult;
import dev.localllm.harness.application.dto.result.ProviderOptionChoiceResult;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocol;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocolException;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderDefinitionDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderDraftDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderModelDto;

class RpcProviderMapperTest {

  private final RpcProviderMapper mapper = Mappers.getMapper(RpcProviderMapper.class);

  @Test
  void toSaveCommand_FullDraft_ReadsEveryValueAndTheKey() {
    // Arrange
    ProviderDraftDto draft = new ProviderDraftDto("Work", "deepseek", "Work DeepSeek",
        "https://api.deepseek.com", "deepseek-flash",
        List.of(new ProviderModelDto("deepseek-flash", 1_048_576, true)),
        Map.of("X-Team", "core"), 65_536, null, " sk-1234 ");

    // Act
    SaveProviderCommand command = mapper.toSaveCommand("Create", draft);

    // Assert
    assertThat(command.mode()).isEqualTo(SaveProviderCommand.Mode.CREATE);
    ProviderDraft converted = command.draft();
    assertThat(converted.provider()).isEqualTo(ProviderId.of("work"));
    assertThat(converted.baseUrl()).isEqualTo(URI.create("https://api.deepseek.com"));
    assertThat(converted.models())
        .containsExactly(new ProviderModel("deepseek-flash", 1_048_576, true));
    assertThat(converted.headers()).containsExactly(Map.entry("X-Team", "core"));
    assertThat(converted.fallbackContextLength()).isEqualTo(65_536);
    assertThat(converted.apiKey()).isNotNull();
    assertThat(converted.apiKey().reveal()).isEqualTo("sk-1234");
  }

  @Test
  void toDraft_KindOptions_PassesThemOrKeepsTheStoredOnesWhenLeftOut() {
    // Arrange
    ProviderDraftDto withOptions = new ProviderDraftDto("claude-code", "claude-code", null, null,
        null, null, null, null, Map.of("auth", "api-key", "effort", "high"), null);
    ProviderDraftDto without = new ProviderDraftDto("claude-code", "claude-code", null, null,
        null, null, null, null, null, null);

    // Act
    ProviderDraft given = mapper.toDraft(withOptions);
    ProviderDraft kept = mapper.toDraft(without);

    // Assert
    assertThat(given.options()).containsOnly(Map.entry("auth", "api-key"),
        Map.entry("effort", "high"));
    assertThat(kept.options()).isNull();
  }

  @Test
  void toPresetDto_PresetWithOptions_SendsTheirTypesChoicesAndDefaults() {
    // Arrange
    ProviderPresetResult preset = new ProviderPresetResult("claude-code", "Claude Code",
        ProviderKind.CLAUDE_CODE, URI.create("https://api.anthropic.com"), "opus", false, null,
        List.of(), List.of(new ProviderOptionResult("auth", ProviderOptionType.CHOICE,
            List.of(new ProviderOptionChoiceResult("subscription", false),
                new ProviderOptionChoiceResult("api-key", true)), "subscription")));

    // Act
    ProviderPresetDto dto = mapper.toPresetDto(preset);

    // Assert
    assertThat(dto.options()).containsExactly(new ProviderOptionDto("auth", "choice",
        List.of(new ProviderOptionChoiceDto("subscription", false),
            new ProviderOptionChoiceDto("api-key", true)), "subscription"));
  }

  @Test
  void toDraft_EmptyValues_FollowThePresetAndKeepTheStoredKey() {
    // Arrange
    ProviderDraftDto draft =
        new ProviderDraftDto("work", "deepseek", null, " ", "", null, null, null, null, "");

    // Act
    ProviderDraft converted = mapper.toDraft(draft);

    // Assert
    assertThat(converted.baseUrl()).isNull();
    assertThat(converted.defaultModel()).isNull();
    assertThat(converted.models()).isEmpty();
    assertThat(converted.headers()).isEmpty();
    assertThat(converted.apiKey()).isNull();
  }

  @Test
  void toSaveCommand_InvalidModeIdOrMissingPreset_AreInvalidParams() {
    // Arrange
    ProviderDraftDto valid = new ProviderDraftDto("work", "deepseek", null, null, null, null,
        null, null, null, null);
    ProviderDraftDto badId = new ProviderDraftDto("bad id!", "deepseek", null, null, null,
        null, null, null, null, null);
    ProviderDraftDto noPreset = new ProviderDraftDto("work", null, null, null, null, null,
        null, null, null, null);

    // Act & Assert
    assertThatThrownBy(() -> mapper.toSaveCommand("replace", valid))
        .isInstanceOfSatisfying(RpcProtocolException.class,
            error -> assertThat(error.getCode()).isEqualTo(RpcProtocol.INVALID_PARAMS));
    assertThatThrownBy(() -> mapper.toSaveCommand("create", badId))
        .isInstanceOf(RpcProtocolException.class);
    assertThatThrownBy(() -> mapper.toSaveCommand("create", noPreset))
        .isInstanceOf(RpcProtocolException.class);
    assertThatThrownBy(() -> mapper.toKind("grpc")).isInstanceOf(RpcProtocolException.class);
  }

  @Test
  void toDraft_AddressThatIsNotAUri_IsAnInvalidAddress() {
    // Arrange
    ProviderDraftDto draft = new ProviderDraftDto("work", "deepseek", null, "http://bad host",
        null, null, null, null, null, null);

    // Act & Assert
    assertThatThrownBy(() -> mapper.toDraft(draft))
        .isInstanceOfSatisfying(InvalidProviderDefinitionException.class, error ->
            assertThat(error.getProblem())
                .isEqualTo(InvalidProviderDefinitionException.Problem.BASE_URL));
  }

  @Test
  void toString_DraftWithKey_MasksTheKey() {
    // Arrange
    ProviderDraftDto draft = new ProviderDraftDto("work", "deepseek", null, null, null, null,
        null, null, null, "sk-secret");

    // Act
    String text = draft.toString();

    // Assert
    assertThat(text).contains("apiKey=***").doesNotContain("sk-secret");
  }

  @Test
  void toDefinitionDto_StoredProvider_WritesWireNamesAndOnlyTheKeyHint() {
    // Arrange
    ProviderDefinitionResult definition = new ProviderDefinitionResult(ProviderId.of("work"),
        "Work", ProviderKind.OPENAI_COMPATIBLE, "deepseek", URI.create("https://api.deepseek.com"),
        "deepseek-v4-pro", List.of(new ProviderModelResult("deepseek-v4-pro", 1_048_576, true)),
        Map.of(), null, Map.of(), ProviderSource.STORED, true, "1234",
        new ProviderOverridesResult("Work", null, null, List.of(), Map.of()));

    // Act
    ProviderDefinitionDto dto = mapper.toDefinitionDto(definition);

    // Assert
    assertThat(dto.provider()).isEqualTo("work");
    assertThat(dto.kind()).isEqualTo("openai-compatible");
    assertThat(dto.source()).isEqualTo("stored");
    assertThat(dto.baseUrl()).isEqualTo("https://api.deepseek.com");
    assertThat(dto.keyHint()).isEqualTo("1234");
    assertThat(dto.overrides()).isNotNull();
    assertThat(dto.overrides().baseUrl()).isNull();
    assertThat(dto.models()).containsExactly(
        new ProviderModelDto("deepseek-v4-pro", 1_048_576, true));
  }
}
