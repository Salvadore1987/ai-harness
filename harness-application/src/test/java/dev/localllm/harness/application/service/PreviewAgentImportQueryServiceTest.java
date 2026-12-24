package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.query.PreviewAgentImportCriteria;
import dev.localllm.harness.application.dto.result.AgentImportResult;
import dev.localllm.harness.application.fixture.FakeProjectDirectoryPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryAgentCatalogPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.port.out.AgentFilePort;

import static org.assertj.core.api.Assertions.assertThat;

class PreviewAgentImportQueryServiceTest {

  /** An empty provider or model is asked for later. */
  @ParameterizedTest
  @CsvSource(nullValues = "-", emptyValue = "", value = {
      // provider, model, harness-model, expected provider, expected model, is the field kept
      "'', inherit, ollama/hf.co/a/b, ollama, hf.co/a/b, false",
      "'', inherit, broken, '', '', true",
      "ollama, qwen, -, ollama, qwen, false",
      "ollama, inherit, -, ollama, '', false",
      "'', opus, -, claude-code, opus, false",
      "'', opus[1m], -, claude-code, opus[1m], false",
      "'', claude-sonnet-5-6, -, claude-code, claude-sonnet-5-6, false",
      "'', qwen, -, '', qwen, false",
      "'', inherit, -, '', '', false",
      "'', '', -, '', '', false"})
  void execute_ProviderAndModel_AreTakenFromTheFile(String provider, String model,
      String harnessModel, String expectedProvider, String expectedModel, boolean fieldKept) {
    // Arrange
    AgentDefinition agent = new AgentDefinition("flow", "d", provider, model, false, List.of(),
        "role", null, null, harnessModel == null ? Map.of("color", "blue")
            : Map.of("color", "blue", "harness-model", harnessModel));

    // Act
    AgentImportResult result = service(agent).execute(
        new PreviewAgentImportCriteria(Path.of("/a.md"), Path.of("/work")));

    // Assert
    assertThat(result.definition().provider()).isEqualTo(expectedProvider);
    assertThat(result.definition().model()).isEqualTo(expectedModel);
    assertThat(result.definition().extra()).containsEntry("color", "blue");
    assertThat(result.definition().extra().containsKey("harness-model")).isEqualTo(fieldKept);
    assertThat(result.taken()).isEmpty();
  }

  private static PreviewAgentImportQueryService service(AgentDefinition agent) {
    FakeProviderCatalogPort providers = new FakeProviderCatalogPort(
        FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.CLAUDE_CODE);
    AgentFilePort files = new AgentFilePort() {
      @Override
      public String text(Path file) {
        throw new UnsupportedOperationException();
      }

      @Override
      public AgentDefinition definition(Path file) {
        return agent;
      }
    };
    return new PreviewAgentImportQueryService(files,
        new AgentCatalog(new InMemoryAgentCatalogPort(), new FakeProjectDirectoryPort()),
        new AgentValidator(providers, new InMemorySkillCatalogPort().catalog()), providers,
        Mappers.getMapper(AgentApplicationMapper.class));
  }
}
