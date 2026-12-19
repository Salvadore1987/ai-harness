package dev.localllm.harness.infrastructure.out.provider;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.ProviderSettings;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.out.file.PrivateFiles;
import dev.localllm.harness.infrastructure.out.provider.mapper.ProvidersFileMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JsonProviderDefinitionAdapterTest {

  private static final ProviderId CLAUDE_WORK = new ProviderId("claude-work");
  private static final ProviderId GPU_BOX = new ProviderId("gpu-box");
  private static final ProviderId CLAUDE_CODE = new ProviderId("claude-code");

  @TempDir
  private Path home;

  @Test
  void findAll_SavedProviders_RestoresThemInOrderWithEveryField() {
    // Arrange
    ProviderSettings claude = claude(null);
    ProviderSettings gpu = gpuBox();
    JsonProviderDefinitionAdapter adapter = adapter();
    adapter.save(claude);
    adapter.save(gpu);

    // Act
    List<ProviderSettings> stored = adapter().findAll();

    // Assert
    assertThat(stored).containsExactly(claude, gpu);
    assertThat(stored.get(1).headers().keySet()).containsExactly("X-Team", "Accept-Language");
  }

  @Test
  void save_ProviderWithOptions_WritesThemAndRestoresThemInOrder() throws IOException {
    // Arrange
    Map<String, String> options = new LinkedHashMap<>();
    options.put("executable", "/opt/claude/bin/claude");
    options.put("auth", "api-key");
    ProviderSettings claudeCode = new ProviderSettings(CLAUDE_CODE, "claude-code", null, null,
        null, List.of(), Map.of(), null, options);

    // Act
    adapter().save(claudeCode);
    List<ProviderSettings> stored = adapter().findAll();

    // Assert
    assertThat(stored).containsExactly(claudeCode);
    assertThat(stored.getFirst().options().keySet()).containsExactly("executable", "auth");
    assertThat(Files.readString(home.resolve("providers.json")))
        .contains("\"options\"", "\"auth\"", "\"api-key\"");
  }

  @Test
  void findAll_EntryWithoutOptions_ReadsNone() throws IOException {
    // Arrange
    Files.writeString(home.resolve("providers.json"),
        "{\"version\":1,\"providers\":[{\"id\":\"claude-work\",\"preset\":\"anthropic\"}]}");

    // Act
    List<ProviderSettings> stored = adapter().findAll();

    // Assert
    assertThat(stored).singleElement()
        .satisfies(settings -> assertThat(settings.options()).isEmpty());
  }

  @Test
  void save_SameId_ReplacesTheProviderInItsPlace() {
    // Arrange
    JsonProviderDefinitionAdapter adapter = adapter();
    adapter.save(claude(null));
    adapter.save(gpuBox());

    // Act
    adapter.save(claude("Claude (работа)"));

    // Assert
    assertThat(adapter.findAll()).extracting(ProviderSettings::displayName)
        .containsExactly("Claude (работа)", "GPU box");
  }

  @Test
  void delete_StoredAndUnknownIds_RemovesOnlyTheStoredOne() {
    // Arrange
    JsonProviderDefinitionAdapter adapter = adapter();
    adapter.save(claude(null));
    adapter.save(gpuBox());

    // Act
    adapter.delete(CLAUDE_WORK);
    adapter.delete(new ProviderId("missing"));

    // Assert
    assertThat(adapter.findAll()).extracting(ProviderSettings::provider)
        .containsExactly(GPU_BOX);
  }

  @Test
  void save_AnyProvider_WritesOwnerOnlyFileWithoutTemporaryFiles() throws IOException {
    // Act
    adapter().save(claude(null));

    // Assert
    Path file = home.resolve("providers.json");
    assertThat(Files.getPosixFilePermissions(file)).isEqualTo(PrivateFiles.OWNER_ONLY);
    try (Stream<Path> files = Files.list(home)) {
      assertThat(files.map(path -> path.getFileName().toString()))
          .containsExactlyInAnyOrder("providers.json", "providers.json.lock");
    }
    assertThat(Files.readString(file)).contains("\"version\" : 1")
        .contains("\"preset\" : \"anthropic\"")
        .doesNotContain("displayName").doesNotContain("baseUrl").doesNotContain("defaultModel")
        .doesNotContain("models").doesNotContain("headers");
  }

  @Test
  void findAll_NoFile_ReturnsNothing() {
    // Act & Assert
    assertThat(adapter().findAll()).isEmpty();
  }

  @Test
  void findAll_InvalidEntry_SkipsItButKeepsItInTheFile() throws IOException {
    // Arrange
    Files.writeString(home.resolve("providers.json"), """
        {"version": 1, "providers": [
          {"id": "Bad Id", "preset": "openai", "baseUrl": "https://api.openai.com/v1"},
          {"id": "no-preset"}
        ]}
        """, StandardCharsets.UTF_8);
    JsonProviderDefinitionAdapter adapter = adapter();

    // Act
    List<ProviderSettings> before = adapter.findAll();
    adapter.save(gpuBox());

    // Assert
    assertThat(before).isEmpty();
    assertThat(adapter.findAll()).extracting(ProviderSettings::provider)
        .containsExactly(GPU_BOX);
    assertThat(Files.readString(home.resolve("providers.json")))
        .contains("Bad Id").contains("no-preset");
  }

  @Test
  void save_FileIsNotJson_FailsAndKeepsTheFile() throws IOException {
    // Arrange
    Path file = home.resolve("providers.json");
    Files.writeString(file, "{ broken", StandardCharsets.UTF_8);
    JsonProviderDefinitionAdapter adapter = adapter();

    // Act & Assert
    assertThat(adapter.findAll()).isEmpty();
    assertThatThrownBy(() -> adapter.save(gpuBox()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("providers.json");
    assertThat(Files.readString(file)).isEqualTo("{ broken");
  }

  private JsonProviderDefinitionAdapter adapter() {
    return new JsonProviderDefinitionAdapter(TestProperties.create(home, false),
        JsonMapper.builder().build(), Mappers.getMapper(ProvidersFileMapper.class));
  }

  private static ProviderSettings claude(@Nullable String displayName) {
    return new ProviderSettings(CLAUDE_WORK, "anthropic", displayName, null, null, List.of(),
        Map.of(), null, Map.of());
  }

  private static ProviderSettings gpuBox() {
    Map<String, String> headers = new LinkedHashMap<>();
    headers.put("X-Team", "ml");
    headers.put("Accept-Language", "ru");
    return new ProviderSettings(GPU_BOX, "ollama-remote", "GPU box",
        URI.create("http://gpu-box.lan:11434"), "qwen3.5:122b",
        List.of(new ProviderModel("qwen3.5:122b", 262_144, true),
            new ProviderModel("qwen3.5:27b", null, false)),
        headers, 32_768, Map.of());
  }
}
