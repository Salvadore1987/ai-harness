package dev.localllm.harness.infrastructure.out.agents;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.ExportAgentCommand;
import dev.localllm.harness.application.dto.query.PreviewAgentImportCriteria;
import dev.localllm.harness.application.dto.result.AgentImportResult;
import dev.localllm.harness.application.dto.result.ExportedAgentResult;
import dev.localllm.harness.application.exception.AgentConflictException;
import dev.localllm.harness.application.fixture.FakeProjectDirectoryPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.service.AgentCatalog;
import dev.localllm.harness.application.service.AgentValidator;
import dev.localllm.harness.application.service.ExportAgentService;
import dev.localllm.harness.application.service.PreviewAgentImportQueryService;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.out.agents.mapper.AgentFileMapper;
import dev.localllm.harness.infrastructure.out.file.AnswerFileAdapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileAgentCatalogAdapterTest {

  private static final AgentName REVIEWER = new AgentName("java-reviewer");
  private static final AgentName WRITER = new AgentName("test-writer");
  private static final AgentName FLOW = new AgentName("flow");
  private static final String REVIEWER_FILE = """
      ---
      name: java-reviewer
      description: Ревьюер Java/Spring-кода. Проверяет корректность, стиль и тесты, файлы не меняет.
      model: fable
      skills:
      - java-spring-reviewer
      permissionMode: plan
      provider: claude-code
      thinking: true
      ---
      Ты ревьюер Java-кода. Отвечай списком замечаний, от блокирующих к мелким.
      Файлы не меняй.
      """;
  private static final String WRITER_FILE = """
      ---
      name: test-writer
      description: Пишет JUnit-тесты по паттерну AAA.
      model: inherit
      harness-model: ollama/qwen3:14b
      ---
      Пиши тесты в стиле Arrange / Act / Assert.
      """;

  @TempDir
  private Path root;

  private Path global;
  private Path project;
  private FileAgentCatalogAdapter adapter;

  @BeforeEach
  void setUp() {
    global = root.resolve("home").resolve("agents");
    project = root.resolve("app");
    AgentFileMapper mapper = Mappers.getMapper(AgentFileMapper.class);
    adapter = new FileAgentCatalogAdapter(TestProperties.create(root.resolve("home"), false),
        new AgentFileParser(mapper), new AgentFileWriter(mapper));
  }

  @Test
  void save_ExamplesOfTheSpec_LosesNothing() throws IOException {
    // Arrange
    Path reviewer = write(global, "java-reviewer", REVIEWER_FILE);
    Path writer = write(global, "test-writer", WRITER_FILE);
    StoredAgent first = adapter.find(REVIEWER, null).orElseThrow();
    StoredAgent second = adapter.find(WRITER, null).orElseThrow();

    // Act
    String revision = adapter.save(first.definition(), null, first.revision());
    adapter.save(second.definition(), null, second.revision());

    // Assert
    // The value has commas, so the YAML writer puts it in quotes.
    assertThat(Files.readString(reviewer)).isEqualTo(REVIEWER_FILE
        .replace("description: Ревьюер", "description: \"Ревьюер")
        .replace("меняет.\n", "меняет.\"\n"));
    assertThat(Files.readString(writer)).isEqualTo(WRITER_FILE);
    assertThat(adapter.find(REVIEWER, null)).contains(new StoredAgent("java-reviewer",
        WorkflowScope.GLOBAL, reviewer, first.definition(), null, revision));
    assertThat(first.definition()).isEqualTo(new AgentDefinition("java-reviewer",
        "Ревьюер Java/Spring-кода. Проверяет корректность, стиль и тесты, файлы не меняет.",
        "claude-code", "fable", true, List.of("java-spring-reviewer"),
        "Ты ревьюер Java-кода. Отвечай списком замечаний, от блокирующих к мелким.\n"
            + "Файлы не меняй.\n",
        PermissionMode.PLAN, null, Map.of()));
    assertThat(second.definition().provider()).isEmpty();
    assertThat(second.definition().extra()).containsEntry("harness-model", "ollama/qwen3:14b");
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void exportAndImport_EveryField_GivesTheSameAgent(boolean modelInherit) throws IOException {
    // Arrange
    AgentFileMapper fileMapper = Mappers.getMapper(AgentFileMapper.class);
    AgentFileAdapter files = new AgentFileAdapter(new AgentFileParser(fileMapper));
    AgentCatalog catalog = new AgentCatalog(adapter, new FakeProjectDirectoryPort());
    FakeProviderCatalogPort providers =
        new FakeProviderCatalogPort(FakeProviderCatalogPort.OLLAMA);
    AgentApplicationMapper mapper = Mappers.getMapper(AgentApplicationMapper.class);
    AgentDefinition agent = new AgentDefinition("flow", "d", "ollama", "hf.co/a/b:Q4", true,
        List.of("one"), "role\n", PermissionMode.PLAN, MemoryScope.GLOBAL,
        Map.of("color", "blue"));
    adapter.save(agent, project, null);

    // Act
    ExportedAgentResult exported = new ExportAgentService(catalog, adapter, files, providers,
        new AnswerFileAdapter(), mapper).execute(new ExportAgentCommand(
            "flow", null, project, modelInherit, root, "", false));
    AgentImportResult imported = new PreviewAgentImportQueryService(files, catalog,
        new AgentValidator(providers, new InMemorySkillCatalogPort().catalog()), providers,
        mapper).execute(new PreviewAgentImportCriteria(root.resolve("flow.md"), project));

    // Assert
    assertThat(exported.file()).isEqualTo(root.resolve("flow.md")).hasContent(exported.markdown());
    assertThat(exported.markdown().contains("model: inherit\n")).isEqualTo(modelInherit);
    assertThat(exported.markdown().contains("harness-model: ollama/hf.co/a/b:Q4\n"))
        .isEqualTo(modelInherit);
    assertThat(exported.foreignModel()).isEqualTo(!modelInherit);
    assertThat(imported.definition()).isEqualTo(agent);
    assertThat(imported.taken()).extracting(AgentImportResult.Taken::scope)
        .containsExactly(WorkflowScope.PROJECT);
  }

  @Test
  void save_ClaudeCodeFile_KeepsUnknownFieldsInTheirOrder() throws IOException {
    // Arrange
    Path file = write(global, "flow", """
        ---
        color: blue
        maxTurns: 10
        name: flow
        tools: Read, Grep
        version: 1.10
        permissionMode: bypassPermissions
        hooks:
          PreToolUse:
          - matcher: Bash
        memory: local
        empty:
        description: d
        skills: one, two
        ---
        role""");
    StoredAgent read = adapter.find(FLOW, null).orElseThrow();

    // Act
    adapter.save(read.definition(), null, read.revision());

    // Assert
    AgentDefinition agent = read.definition();
    assertThat(agent.skills()).containsExactly("one", "two");
    assertThat(agent.permissionMode()).isNull();
    assertThat(agent.memory()).isNull();
    assertThat(agent.extra().keySet()).containsExactly("color", "maxTurns", "tools", "version",
        "permissionMode", "hooks", "memory", "empty");
    assertThat(adapter.find(FLOW, null).orElseThrow().definition()).isEqualTo(agent);
    assertThat(Files.readString(file)).startsWith("---\nname: flow\ndescription: d\n")
        .contains("version: 1.10\n", "permissionMode: bypassPermissions\n", "memory: local\n")
        .endsWith("---\nrole");
  }

  @ParameterizedTest
  @CsvSource({"plan,PLAN", "default,MANUAL", "acceptEdits,ACCEPT_EDITS", "auto,AUTO"})
  void find_PermissionMode_IsReadAndWrittenAsInClaudeCode(String value, PermissionMode mode)
      throws IOException {
    // Arrange
    Path file = write(global, "flow", "---\nname: flow\npermissionMode: " + value + "\n---\n");

    // Act
    StoredAgent read = adapter.find(FLOW, null).orElseThrow();
    adapter.save(read.definition(), null, read.revision());

    // Assert
    assertThat(read.definition().permissionMode()).isEqualTo(mode);
    assertThat(Files.readString(file)).contains("permissionMode: " + value + "\n");
  }

  @ParameterizedTest
  @CsvSource({"user,GLOBAL", "project,PROJECT"})
  void find_Memory_IsReadAndWrittenAsInClaudeCode(String value, MemoryScope scope)
      throws IOException {
    // Arrange
    Path file = write(global, "flow", "---\nname: flow\nmemory: " + value + "\n---\n");

    // Act
    StoredAgent read = adapter.find(FLOW, null).orElseThrow();
    adapter.save(read.definition(), null, read.revision());

    // Assert
    assertThat(read.definition().memory()).isEqualTo(scope);
    assertThat(Files.readString(file)).contains("memory: " + value + "\n");
  }

  @ParameterizedTest
  @ValueSource(strings = {"true", "no", "~", "null", "123", "1e3", "0x1F", "0o14", "012", "1_000",
      "1.5", ".inf", ".5", "+1", "2026-12-20", " leading", "trailing ", "a: b", "a #b", "#x",
      "- a", "*a", "&a", "!t", "|", "'q'", "[a]", "{a}", "tab\there", "line\n", "\nline",
      "  two\nlines", "a\n---\nb", "---", "a\r\nb", "😀 ё", "\u0007", "<<", "="})
  void save_TextYamlCouldMisread_ComesBackUnchanged(String text) {
    // Arrange
    AgentDefinition agent = new AgentDefinition("flow", text, text, text, false, List.of(text),
        text, null, MemoryScope.GLOBAL, Map.of("x", text, "nested", List.of(Map.of("y", text))));

    // Act
    adapter.save(agent, project, null);

    // Assert
    StoredAgent read = adapter.find(FLOW, project).orElseThrow();
    assertThat(read.error()).isNull();
    assertThat(read.definition()).isEqualTo(agent);
  }

  @Test
  void save_BodyWithWindowsLinesAndDashes_KeepsItUnchanged() throws IOException {
    // Arrange
    String body = "\r\n  роль\r\n---\r\nещё\n\n";
    Path file = write(global, "flow", "\uFEFF---\r\nname: flow\r\n---\r\n" + body);
    StoredAgent read = adapter.find(FLOW, null).orElseThrow();

    // Act
    adapter.save(read.definition(), null, read.revision());

    // Assert
    assertThat(Files.readString(file)).isEqualTo("---\nname: flow\n---\n" + body);
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {
      "просто текст                              | между строками ---",
      "---\\nname: flow                          | между строками ---",
      "---\\n---\\nроль                          | имя: значение",
      "---\\n- a\\n---\\n                        | имя: значение",
      "---\\nname: flow\\nmodel: [oops\\n---\\n   | строка ",
      "---\\nname: flow\\nmodel: a\\nmodel: b\\n---\\n | строка 4",
      "---\\nname: flow\\na: &x b\\nmodel: *x\\n---\\n | ссылки YAML",
      "---\\nname: other\\n---\\n                 | name должен совпадать",
      "---\\nmodel: opus\\n---\\n                 | name — до 64 символов",
      "---\\nname: flow\\nmodel: 4.10\\n---\\n     | model должно быть строкой",
      "---\\nname: flow\\nthinking: maybe\\n---\\n | thinking должно быть",
      "---\\nname: flow\\nskills: [a, 1]\\n---\\n  | skills должно быть"})
  void find_FileWithAMistake_TellsWhatIsWrong(String content, String reason) throws IOException {
    // Arrange
    write(global, "flow", content.replace("\\n", "\n"));

    // Act
    StoredAgent agent = adapter.find(FLOW, null).orElseThrow();

    // Assert
    assertThat(agent.definition()).isNull();
    assertThat(agent.error()).contains(reason);
    assertThat(agent.revision()).hasSize(64);
  }

  @Test
  void find_FileNotInUtf8_IsUnreadableWithARevision() throws IOException {
    // Arrange
    Files.createDirectories(global);
    Files.write(global.resolve("flow.md"),
        "---\nname: flow\n---\n\u00e9".getBytes(StandardCharsets.ISO_8859_1));

    // Act
    StoredAgent agent = adapter.find(FLOW, null).orElseThrow();

    // Assert
    assertThat(agent.error()).startsWith("файл не прочитан");
    assertThat(agent.revision()).hasSize(64);
  }

  @Test
  void list_BothScopes_KeepsTheHiddenGlobalAgentAfterTheProjectOne() throws IOException {
    // Arrange
    Path local = project.resolve(".harness/agents");
    write(global, "flow", "---\nname: flow\n---\n");
    write(global, "alpha", "---\nname: alpha\n---\n");
    write(local, "flow", "broken");
    write(local, "My Agent", "---\nname: My Agent\n---\n");
    Files.writeString(local.resolve("notes.txt"), "x");

    // Act
    List<StoredAgent> agents = adapter.list(project);

    // Assert
    assertThat(agents).extracting(StoredAgent::name)
        .containsExactly("My Agent", "alpha", "flow", "flow");
    assertThat(agents).extracting(StoredAgent::scope).isEqualTo(Arrays.asList(
        WorkflowScope.PROJECT, WorkflowScope.GLOBAL, WorkflowScope.PROJECT, WorkflowScope.GLOBAL));
    assertThat(agents.getFirst().error()).startsWith("name — до 64 символов");
    assertThat(adapter.list(null)).extracting(StoredAgent::name).containsExactly("alpha", "flow");
  }

  @Test
  void save_FileChangedOutside_KeepsTheFile() throws IOException {
    // Arrange
    Path file = write(global, "java-reviewer", REVIEWER_FILE);
    StoredAgent read = adapter.find(REVIEWER, null).orElseThrow();
    String changed = REVIEWER_FILE + "Ещё строка.\n";
    Files.writeString(file, changed);

    // Act & Assert
    assertThatThrownBy(() -> adapter.save(read.definition(), null, read.revision()))
        .isInstanceOf(AgentConflictException.class);
    assertThatThrownBy(() -> adapter.save(read.definition(), null, null))
        .isInstanceOf(AgentConflictException.class);
    assertThat(Files.readString(file)).isEqualTo(changed);
  }

  @Test
  void delete_ExistingFile_RemovesItOnce() throws IOException {
    // Arrange
    write(global, "java-reviewer", REVIEWER_FILE);

    // Act & Assert
    assertThat(adapter.delete(REVIEWER, null)).isTrue();
    assertThat(adapter.delete(REVIEWER, null)).isFalse();
    assertThat(adapter.find(REVIEWER, null)).isEmpty();
  }

  private static Path write(Path directory, String name, String content) throws IOException {
    Files.createDirectories(directory);
    return Files.writeString(directory.resolve(name + ".md"), content);
  }
}
