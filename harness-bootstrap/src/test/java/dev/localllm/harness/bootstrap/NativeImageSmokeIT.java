package dev.localllm.harness.bootstrap;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;

import dev.localllm.harness.infrastructure.fixture.EchoMcpServer;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the native executable against a stubbed Ollama and a stdio MCP server, so that missing
 * reachability metadata shows up before a release rather than at the user.
 *
 * <p>Started with {@code ./gradlew :harness-bootstrap:test -PincludeTags=native}, which builds
 * the image first.
 */
@Tag("native")
class NativeImageSmokeIT {

  @RegisterExtension
  static WireMockExtension ollama = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  private static final Path BINARY = Path.of(System.getProperty("harness.native.binary", ""));
  private static final String MODEL = "qwen3.5:27b";
  private static final String CHUNK =
      "{\"model\":\"" + MODEL + "\",\"message\":{\"role\":\"assistant\",%s},%s}\n";
  private static final String DONE =
      "\"done\":true,\"done_reason\":\"stop\",\"prompt_eval_count\":20,\"eval_count\":3";

  private static final String OPENAI_USAGE = "data: {\"id\":\"c1\","
      + "\"object\":\"chat.completion.chunk\",\"created\":1,\"model\":\"local-model\","
      + "\"choices\":[],\"usage\":{\"prompt_tokens\":20,\"completion_tokens\":3,"
      + "\"total_tokens\":23,\"prompt_tokens_details\":{\"cached_tokens\":4},"
      + "\"completion_tokens_details\":{\"reasoning_tokens\":1}}}\n\n";

  @TempDir
  private Path home;

  @TempDir
  private Path cwd;

  @BeforeEach
  void stubOllama() throws IOException {
    ollama.stubFor(post("/api/show").willReturn(okJson(
        "{\"details\":{\"parameter_size\":\"27B\"},"
            + "\"capabilities\":[\"completion\",\"tools\",\"thinking\"]}")));
    ollama.stubFor(get("/api/ps").willReturn(okJson(
        "{\"models\":[{\"name\":\"" + MODEL + "\",\"context_length\":65536}]}")));
    ollama.stubFor(get("/api/tags").willReturn(okJson(
        "{\"models\":[{\"name\":\"" + MODEL + "\",\"model\":\"" + MODEL + "\"}]}")));
    ollama.stubFor(post("/api/chat").atPriority(10).willReturn(stream(answer("готово"))));
    Files.writeString(cwd.resolve("Calc.java"), "class Calc {}\n", StandardCharsets.UTF_8);
    String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    Files.writeString(home.resolve("mcp.json"), """
        {"mcpServers": {"echo": {"command": "%s", "args": ["-cp", "%s", "%s"]}}}
        """.formatted(java, System.getProperty("java.class.path"),
        EchoMcpServer.class.getName()), StandardCharsets.UTF_8);
  }

  @Test
  void version_StartsWithinASecond() {
    // Arrange: macOS checks a freshly built executable on its first launch, which takes ~2 s
    run(List.of("--version"), "");

    // Act
    Result result = run(List.of("--version"), "");

    // Assert
    assertThat(result.exitCode()).isZero();
    assertThat(result.stdout()).contains("harness 0.1.0");
    assertThat(result.elapsed()).isLessThan(Duration.ofSeconds(1));
  }

  @Test
  void repl_SlashCommands_RunWithoutReflectionErrors() {
    // Act
    Result result = run(List.of(),
        "/help\n/tools\n/model\n/context\n/sessions\n/think off\n/mode agent\n/exit\n");

    // Assert
    assertThat(result.exitCode()).isZero();
    assertThat(result.stdout())
        .contains("/compact", "read_file", "mcp__echo__echo", MODEL, "65536", "Режим: auto");
  }

  @Test
  void modelCommands_ListPsAndStop_PrintAndUnloadModels() {
    // Arrange
    ollama.stubFor(get("/api/ps").willReturn(okJson("{\"models\":[{\"name\":\"" + MODEL
        + "\",\"size\":19744124896,\"size_vram\":19744124896,\"context_length\":32768,"
        + "\"expires_at\":\"2318-01-01T00:00:00.5+05:00\"}]}")));
    ollama.stubFor(post("/api/generate").willReturn(okJson("{\"done\":true}")));

    // Act
    Result list = run(List.of("list"), "");
    Result ps = run(List.of("ps"), "");
    Result repl = run(List.of(), "/list\n/ps\n/stop " + MODEL + "\n/exit\n");

    // Assert
    assertThat(list.exitCode()).isZero();
    assertThat(list.stdout()).contains("* " + MODEL, "thinking tools");
    assertThat(ps.exitCode()).isZero();
    assertThat(ps.stdout()).contains(MODEL, "20 GB", "100% GPU", "32768", "бессрочно");
    assertThat(repl.stdout()).contains("ВОЗМОЖНОСТИ", "ВЫГРУЗКА", "PID",
        "Модель остановлена: " + MODEL);
  }

  @Test
  void printMode_ChatTurn_AnswersAndStoresSession() throws IOException {
    // Act
    Result result = run(List.of("-p", "привет"), "");

    // Assert
    assertThat(result.exitCode()).isZero();
    assertThat(result.stdout()).contains("готово");
    try (Stream<Path> sessions = Files.list(home.resolve("sessions"))) {
      assertThat(sessions).singleElement();
    }
  }

  @Test
  void workflowRun_TwoAgentsWithoutTerminal_PrintsTheResultAndStoresTheRun() throws IOException {
    // Arrange
    Path workflows = Files.createDirectories(home.resolve("workflows"));
    Files.writeString(workflows.resolve("duo.yml"), """
        name: duo
        start: read
        nodes:
          read:
            type: agent
            provider: ollama
            model: %s
            tools: [read_file]
            prompt: "Прочитай Calc.java: {{input}}"
            outcomes:
              done: [sum]
          sum:
            type: agent
            agent: summarizer
            prompt: "Подведи итог: {{read}}"
            outcomes:
              done: [end]
        """.formatted(MODEL), StandardCharsets.UTF_8);
    Files.writeString(Files.createDirectories(home.resolve("agents")).resolve("summarizer.md"), """
        ---
        name: summarizer
        description: Подводит итог
        permissionMode: plan
        provider: ollama
        model: %s
        ---
        Ты подводишь итоги.
        """.formatted(MODEL), StandardCharsets.UTF_8);
    String folder = cwd.toString();

    // Act
    Result listed = run(List.of("workflow", "--cwd", folder, "list"), "");
    Result result = run(List.of("workflow", "--cwd", folder, "run", "duo", "-p", "сложение"),
        "");
    Result runs = run(List.of("workflow", "--cwd", folder, "runs"), "");

    // Assert
    assertThat(listed.stdout()).containsPattern("duo +общий +0");
    assertThat(result.exitCode()).as(result.stderr()).isZero();
    assertThat(result.stdout()).isEqualTo("готово\n");
    assertThat(result.stderr()).contains("  ollama — read, sum (агент summarizer, только читает)",
        "✓ read → done", "✓ sum → done", "✓ Запуск завершён");
    assertThat(runs.stdout()).contains("duo", "завершён", "сложение");
    ollama.verify(postRequestedFor(urlEqualTo("/api/chat"))
        .withRequestBody(matchingJsonPath("$.messages[1].content",
            containing("Подведи итог: готово")))
        .withRequestBody(matchingJsonPath("$.messages[0].content",
            containing("Ты подводишь итоги."))));
    try (Stream<Path> files = Files.walk(home.resolve("workflow-runs"))) {
      Path snapshot = files.filter(file -> file.endsWith("run.json")).findFirst().orElseThrow();
      assertThat(Files.readString(snapshot)).contains("\"agents\"", "Ты подводишь итоги.");
    }
  }

  @Test
  void agentsCommands_AddEditValidateListRemove_WorkOnTheFile() throws IOException {
    // Arrange
    String folder = cwd.toString();
    Path file = cwd.resolve(".harness/agents/reviewer.md");

    // Act
    Result added = run(List.of("agents", "--cwd", folder, "add", "reviewer", "--description",
        "Ревьюер", "--provider", "ollama", "--model", MODEL, "--permission-mode", "plan"), "");
    Result edited = run(List.of("agents", "--cwd", folder, "edit", "reviewer", "--thinking",
        "--memory", "user"), "");
    String content = Files.readString(file, StandardCharsets.UTF_8);
    Result validated = run(List.of("agents", "--cwd", folder, "validate"), "");
    Result listed = run(List.of("agents", "--cwd", folder, "list"), "");
    Result repl = run(List.of(), "/agents\n/exit\n");
    Path exportedFile = cwd.resolve("exported.md");
    Result exported = run(List.of("agents", "--cwd", folder, "export", "reviewer",
        exportedFile.toString(), "--model-inherit"), "");
    Result imported = run(List.of("agents", "--cwd", folder, "import", exportedFile.toString(),
        "--force"), "");
    Result document = run(List.of("agents", "--cwd", folder, "doc", folder), "");
    String importedContent = Files.readString(file, StandardCharsets.UTF_8);
    Result removed = run(List.of("agents", "--cwd", folder, "remove", "reviewer"), "");

    // Assert
    assertThat(added.exitCode()).as(added.stderr()).isZero();
    assertThat(edited.exitCode()).as(edited.stderr()).isZero();
    assertThat(content).contains("name: reviewer\n", "description: Ревьюер\n",
        "permissionMode: plan\n", "memory: user\n", "provider: ollama\n", "thinking: true\n");
    assertThat(validated.exitCode()).as(validated.stdout()).isZero();
    assertThat(listed.stdout()).containsPattern("reviewer +проекта +0 +Ревьюер +" + file);
    assertThat(repl.stdout()).containsPattern("reviewer +проекта +0 +Ревьюер");
    assertThat(exported.exitCode()).as(exported.stderr()).isZero();
    assertThat(imported.exitCode()).as(imported.stderr()).isZero();
    assertThat(importedContent).isEqualTo(content);
    assertThat(document.exitCode()).as(document.stderr()).isZero();
    assertThat(cwd.resolve("harness-agents.md")).content().contains("## reviewer");
    assertThat(removed.exitCode()).as(removed.stderr()).isZero();
    assertThat(file).doesNotExist();
  }

  @Test
  void agentCreate_WithoutTerminal_IsOfferedWithItsFieldsAndNotWritten() {
    // Arrange
    ollama.stubFor(post("/api/chat").inScenario("agent")
        .whenScenarioStateIs(Scenario.STARTED).willSetStateTo("called")
        .willReturn(stream(String.format(CHUNK, "\"content\":\"\",\"tool_calls\":["
            + "{\"function\":{\"name\":\"agent_create\",\"arguments\":{\"scope\":\"global\","
            + "\"definition\":{\"name\":\"tester\",\"description\":\"Tests\","
            + "\"provider\":\"ollama\",\"model\":\"" + MODEL + "\",\"systemPrompt\":\"Test\"}}"
            + "}}]", "\"done\":false")
            + String.format(CHUNK, "\"content\":\"\"", DONE))));

    // Act
    Result result = run(List.of("-p", "создай агента tester"), "");

    // Assert
    assertThat(result.exitCode()).as(result.stderr()).isZero();
    ollama.verify(postRequestedFor(urlEqualTo("/api/chat"))
        .withRequestBody(containing("acceptEdits"))
        .withRequestBody(containing("who could not be asked")));
    assertThat(home.resolve("agents/tester.md")).doesNotExist();
  }

  @Test
  void printMode_ChatTurnWithMemorySave_StoresTheFactAndReportsIt() throws IOException {
    // Arrange
    ollama.stubFor(post("/api/chat").inScenario("memory")
        .whenScenarioStateIs(Scenario.STARTED).willSetStateTo("saved")
        .willReturn(stream(String.format(CHUNK, "\"content\":\"\",\"tool_calls\":["
            + "{\"function\":{\"name\":\"memory_save\",\"arguments\":"
            + "{\"text\":\"Тесты по AAA\"}}}]", "\"done\":false")
            + String.format(CHUNK, "\"content\":\"\"", DONE))));

    // Act
    Result result = run(List.of("-p", "запомни: тесты по AAA"), "");

    // Assert
    assertThat(result.exitCode()).isZero();
    assertThat(result.stdout()).contains("готово");
    assertThat(result.stderr()).contains("Запомнено (общая):", "Тесты по AAA");
    assertThat(Files.readString(home.resolve("memory.jsonl"), StandardCharsets.UTF_8))
        .contains("Тесты по AAA");
  }

  @Test
  void chatTurnWithSkill_ListsLoadsAndShowsTheSkill() throws IOException {
    // Arrange
    Path folder = home.resolve("skills").resolve("review");
    Files.createDirectories(folder);
    Files.writeString(folder.resolve("SKILL.md"), """
        ---
        name: review
        description: Review a change
        ---
        Проверь тесты
        """, StandardCharsets.UTF_8);
    ollama.stubFor(post("/api/chat").inScenario("skill")
        .whenScenarioStateIs(Scenario.STARTED).willSetStateTo("loaded")
        .willReturn(stream(String.format(CHUNK, "\"content\":\"\",\"tool_calls\":["
            + "{\"function\":{\"name\":\"skill\",\"arguments\":{\"name\":\"review\"}}}]",
            "\"done\":false") + String.format(CHUNK, "\"content\":\"\"", DONE))));

    // Act
    Result turn = run(List.of("-p", "посмотри изменение"), "");
    Result repl = run(List.of(), "/skills\n/exit\n");

    // Assert
    assertThat(turn.exitCode()).isZero();
    assertThat(turn.stdout()).contains("готово");
    ollama.verify(postRequestedFor(urlEqualTo("/api/chat"))
        .withRequestBody(matchingJsonPath("$.messages[0].content",
            containing("- review: Review a change")))
        .withRequestBody(matchingJsonPath("$.messages[3].content",
            containing("Проверь тесты"))));
    assertThat(repl.stdout()).contains("review", "общий", "Review a change");
  }

  @Test
  void printMode_AgentTurnWithBuiltinAndMcpTools_SendsToolResultsBack() {
    // Arrange
    ollama.stubFor(post("/api/chat").inScenario("agent")
        .whenScenarioStateIs(Scenario.STARTED).willSetStateTo("called")
        .willReturn(stream(String.format(CHUNK, "\"content\":\"\",\"tool_calls\":["
            + "{\"function\":{\"name\":\"read_file\",\"arguments\":{\"path\":\"Calc.java\"}}},"
            + "{\"function\":{\"name\":\"mcp__echo__echo\",\"arguments\":{\"text\":\"hi\"}}}]",
            "\"done\":false") + String.format(CHUNK, "\"content\":\"\"", DONE))));

    // Act
    Result result = run(List.of("--mode", "agent", "-p", "прочитай Calc.java"), "");

    // Assert
    assertThat(result.exitCode()).isZero();
    assertThat(result.stdout()).contains("готово");
    ollama.verify(postRequestedFor(urlEqualTo("/api/chat"))
        .withRequestBody(matchingJsonPath("$.messages[3].role", equalTo("tool")))
        .withRequestBody(matchingJsonPath("$.messages[3].content", containing("class Calc {}")))
        .withRequestBody(matchingJsonPath("$.messages[4].content", equalTo("echo: hi\n\ndone"))));
  }

  @Test
  void printMode_AgentTurnWithOpenAiCompatibleProvider_StreamsToolCallsAndSendsResultsBack()
      throws IOException {
    // Arrange: a stored provider of the custom preset that needs no key
    Files.writeString(home.resolve("providers.json"), """
        {"version": 1, "providers": [{"id": "local-openai", "preset": "openai-compatible",
          "baseUrl": "%s/v1", "defaultModel": "local-model"}]}
        """.formatted(ollama.baseUrl()), StandardCharsets.UTF_8);
    ollama.stubFor(get("/v1/models").willReturn(okJson("{\"object\":\"list\",\"data\":["
        + "{\"id\":\"local-model\",\"object\":\"model\",\"context_length\":32768}]}")));
    ollama.stubFor(post("/v1/chat/completions").inScenario("openai")
        .whenScenarioStateIs(Scenario.STARTED).willSetStateTo("called")
        .willReturn(sse(openAiChunk("{\"reasoning_content\":\"Читаю файл\"}", null)
            + openAiChunk("{\"tool_calls\":[{\"index\":0,\"id\":\"call_1\","
                + "\"type\":\"function\",\"function\":{\"name\":\"read_file\","
                + "\"arguments\":\"{\\\"path\\\":\"}}]}", null)
            + openAiChunk("{\"tool_calls\":[{\"index\":1,\"id\":\"call_2\","
                + "\"type\":\"function\",\"function\":{\"name\":\"mcp__echo__echo\","
                + "\"arguments\":\"{\\\"text\\\":\\\"hi\\\"}\"}}]}", null)
            + openAiChunk("{\"tool_calls\":[{\"index\":0,"
                + "\"function\":{\"arguments\":\"\\\"Calc.java\\\"}\"}}]}", null)
            + openAiChunk("{}", "tool_calls") + OPENAI_USAGE + "data: [DONE]\n\n")));
    ollama.stubFor(post("/v1/chat/completions").inScenario("openai")
        .whenScenarioStateIs("called")
        .willReturn(sse(openAiChunk("{\"content\":\"готово\"}", "stop") + OPENAI_USAGE
            + "data: [DONE]\n\n")));

    // Act: a tool turn, then a new process that continues the session
    Result result = run(List.of("--provider", "local-openai", "--mode", "agent",
        "-p", "прочитай Calc.java"), "", Map.of("HARNESS_MASTER_KEY_STORE", "file"));
    Result resumed = run(List.of("--resume", "-p", "а ещё?"), "",
        Map.of("HARNESS_MASTER_KEY_STORE", "file"));

    // Assert
    assertThat(result.exitCode()).isZero();
    assertThat(result.stdout()).contains("готово");
    assertThat(resumed.exitCode()).as(resumed.stderr()).isZero();
    assertThat(resumed.stdout()).contains("готово").doesNotContain("Exception");
    ollama.verify(postRequestedFor(urlEqualTo("/v1/chat/completions"))
        .withRequestBody(matchingJsonPath("$.messages[5].role", equalTo("assistant")))
        .withRequestBody(matchingJsonPath("$.messages[5].content", equalTo("готово")))
        .withRequestBody(matchingJsonPath("$.messages[6].content", containing("а ещё?"))));
    ollama.verify(postRequestedFor(urlEqualTo("/v1/chat/completions"))
        .withRequestBody(matchingJsonPath("$.tools[0].type", equalTo("function")))
        .withRequestBody(matchingJsonPath("$.messages[2].tool_calls[1].id", equalTo("call_2")))
        .withRequestBody(matchingJsonPath("$.messages[3].role", equalTo("tool")))
        .withRequestBody(matchingJsonPath("$.messages[3].content", containing("class Calc {}")))
        .withRequestBody(matchingJsonPath("$.messages[4].content", containing("echo: hi"))));
  }

  @Test
  void providersCommands_AddListTestRemove_StoreTheKeyOutsideTheConfiguration()
      throws IOException {
    // Arrange: a DeepSeek preset pointed at the stub, the key passed through stdin
    ollama.stubFor(get("/v1/models").willReturn(okJson("{\"object\":\"list\",\"data\":["
        + "{\"id\":\"deepseek-v4-pro\",\"object\":\"model\",\"context_window\":1048576}]}")));
    ollama.stubFor(post("/v1/chat/completions").willReturn(sse(
        openAiChunk("{\"reasoning_content\":\"short\"}", null)
            + openAiChunk("{\"content\":\"OK\"}", "stop") + OPENAI_USAGE
            + "data: [DONE]\n\n")));
    Map<String, String> env = Map.of("HARNESS_MASTER_KEY_STORE", "file");

    // Act
    Result added = run(List.of("providers", "add", "work", "--preset", "deepseek",
        "--base-url", ollama.baseUrl() + "/v1", "--api-key-stdin"), "sk-smoke-1234\n", env);
    Result listed = run(List.of("providers", "list"), "", env);
    Result tested = run(List.of("providers", "test", "work"), "", env);
    Result removed = run(List.of("providers", "remove", "work", "--yes"), "", env);

    // Assert
    assertThat(added.exitCode()).as(added.stderr()).isZero();
    assertThat(added.stdout()).contains("Провайдер work добавлен").doesNotContain("sk-smoke");
    assertThat(listed.stdout()).containsPattern("work +openai +deepseek-v4-pro +••••1234");
    assertThat(tested.exitCode()).as(tested.stdout()).isZero();
    assertThat(tested.stdout()).contains("Провайдер work работает: моделей 1");
    ollama.verify(postRequestedFor(urlEqualTo("/v1/chat/completions"))
        .withHeader("Authorization", equalTo("Bearer sk-smoke-1234")));
    assertThat(removed.stdout()).contains("Провайдер work удалён");
    assertThat(Files.readString(home.resolve("providers.json"), StandardCharsets.UTF_8))
        .doesNotContain("sk-smoke", "\"work\"");
  }

  @Test
  void kbCommands_IndexSearchExportAndImport_MoveACollectionToANewName() throws IOException {
    // Arrange: one chunk, so that every request embeds one text
    stubEmbeddings();
    Path ports = Files.writeString(cwd.resolve("ports.md"), "Порт 7431\n",
        StandardCharsets.UTF_8);
    Path bundle = home.resolve("docs.zip");
    ollama.stubFor(post("/api/chat").inScenario("knowledge")
        .whenScenarioStateIs(Scenario.STARTED).willSetStateTo("searched")
        .willReturn(stream(String.format(CHUNK, "\"content\":\"\",\"tool_calls\":["
            + "{\"function\":{\"name\":\"knowledge_search\",\"arguments\":"
            + "{\"query\":\"порт\"}}}]", "\"done\":false")
            + String.format(CHUNK, "\"content\":\"\"", DONE))));

    // Act
    Result added = run(List.of("kb", "add", "docs", ports.toString()), "");
    Result indexed = run(List.of("kb", "index", "docs"), "");
    Result found = run(List.of("kb", "search", "порт"), "");
    Result turn = run(List.of("-p", "какой порт?"), "");
    Result exported = run(List.of("kb", "export", "docs", bundle.toString()), "");
    Result imported = run(List.of("kb", "import", bundle.toString()), "");
    Result listed = run(List.of("kb"), "");

    // Assert
    assertThat(added.exitCode()).as(added.stderr()).isZero();
    assertThat(indexed.exitCode()).as(indexed.stderr()).isZero();
    assertThat(indexed.stdout()).contains("обработано документов — 1, фрагментов — 1");
    assertThat(found.stdout()).contains("[docs]", "ports.md:1-1", "Порт 7431");
    assertThat(turn.stdout()).contains("готово");
    ollama.verify(postRequestedFor(urlEqualTo("/api/chat"))
        .withRequestBody(matchingJsonPath("$.messages[3].role", equalTo("tool")))
        .withRequestBody(matchingJsonPath("$.messages[3].content", containing("Порт 7431"))));
    assertThat(exported.exitCode()).as(exported.stderr()).isZero();
    assertThat(bundle).isNotEmptyFile();
    assertThat(imported.stdout())
        .contains("Загружена коллекция docs-2: документов — 1, фрагментов — 1")
        .doesNotContain("заново");
    assertThat(listed.stdout()).contains("docs-2", "qwen3-embedding:0.6b");
  }

  @Test
  void printMode_AgentTurnInTextJsonMode_ReadsTheToolBlock() {
    // Arrange
    ollama.stubFor(post("/api/chat").inScenario("text-json")
        .whenScenarioStateIs(Scenario.STARTED).willSetStateTo("called")
        .willReturn(stream(answer("Читаю.\\n```tool\\n{\\\"name\\\":\\\"read_file\\\","
            + "\\\"args\\\":{\\\"path\\\":\\\"Calc.java\\\"}}\\n```"))));

    // Act
    Result result = run(List.of("--mode", "agent", "-p", "прочитай Calc.java"), "",
        Map.of("HARNESS_DEFAULT_TOOL_CALL_MODE", "text-json"));

    // Assert
    assertThat(result.exitCode()).isZero();
    assertThat(result.stdout()).contains("готово").doesNotContain("```tool");
    ollama.verify(postRequestedFor(urlEqualTo("/api/chat"))
        .withRequestBody(matchingJsonPath("$.messages[3].content",
            containing("TOOL_RESULT read_file:"))));
  }

  @Test
  void repl_CompactAndResume_RewriteAndReadTheSession() {
    // Arrange
    Result first = run(List.of(), "первое\nвторое\n/compact\n/exit\n");

    // Act
    Result resumed = run(List.of("--resume", "-p", "третье"), "");

    // Assert
    assertThat(first.exitCode()).isZero();
    assertThat(resumed.exitCode()).isZero();
    assertThat(resumed.stdout()).contains("готово");
  }

  @Test
  void printMode_OllamaDown_ReportsTheErrorAndFails() {
    // Act
    Result result = run(List.of("-p", "привет"), "",
        Map.of("HARNESS_OLLAMA_BASE_URL", "http://localhost:1"));

    // Assert
    assertThat(result.exitCode()).isNotZero();
    assertThat(result.stdout() + result.stderr()).contains("✗");
  }

  @Test
  void serve_InitializeAndTurnSend_StreamsTheAnswerAsNotifications() throws Exception {
    // Arrange
    ProcessBuilder builder = new ProcessBuilder(BINARY.toString(), "serve", "--stdio");
    builder.environment().put("HARNESS_HOME", home.toString());
    builder.environment().put("HARNESS_OLLAMA_BASE_URL", ollama.baseUrl());
    Path err = home.resolve("serve-stderr.txt");
    builder.redirectError(err.toFile());
    Process process = builder.start();
    List<String> lines = new ArrayList<>();

    // Act
    try (BufferedReader stdout = new BufferedReader(
        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
      OutputStream stdin = process.getOutputStream();
      stdin.write(("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\","
          + "\"params\":{\"protocolVersion\":\"4\"}}\n"
          + "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"session.start\","
          + "\"params\":{\"cwd\":\"" + cwd.toString().replace("\\", "\\\\") + "\"}}\n")
          .getBytes(StandardCharsets.UTF_8));
      stdin.flush();
      readUntil(stdout, lines, "\"id\":2");
      stdin.write(("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"turn.send\","
          + "\"params\":{\"text\":\"привет\"}}\n").getBytes(StandardCharsets.UTF_8));
      stdin.flush();
      readUntil(stdout, lines, "turn.complete");
      stdin.write("{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"shutdown\"}\n"
          .getBytes(StandardCharsets.UTF_8));
      stdin.close();
      readUntil(stdout, lines, "\"id\":4");
    }
    boolean exited = process.waitFor(60, TimeUnit.SECONDS);

    // Assert
    assertThat(exited).isTrue();
    assertThat(process.exitValue()).isZero();
    assertThat(lines).allSatisfy(line -> assertThat(line).startsWith("{\"jsonrpc\":\"2.0\""));
    assertThat(String.join("\n", lines))
        .contains("\"turnId\"", "\"method\":\"turn.content\"", "готово",
            "\"status\":\"completed\"")
        .doesNotContain("\"error\"");
    assertThat(Files.readString(err, StandardCharsets.UTF_8))
        .doesNotContain("MissingReflectionRegistrationError", "Exception");
  }

  @Test
  void serve_ProviderMethods_SaveListAndDeleteAProviderWithoutEchoingTheKey() throws Exception {
    // Arrange
    ProcessBuilder builder = new ProcessBuilder(BINARY.toString(), "serve", "--stdio");
    builder.environment().put("HARNESS_HOME", home.toString());
    builder.environment().put("HARNESS_OLLAMA_BASE_URL", ollama.baseUrl());
    builder.environment().put("HARNESS_MASTER_KEY_STORE", "file");
    Path err = home.resolve("serve-providers-stderr.txt");
    builder.redirectError(err.toFile());
    Process process = builder.start();
    List<String> lines = new ArrayList<>();
    String draft = "{\"provider\":\"work\",\"preset\":\"deepseek\","
        + "\"apiKey\":\"sk-native-9876\"}";

    // Act
    try (BufferedReader stdout = new BufferedReader(
        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
      OutputStream stdin = process.getOutputStream();
      send(stdin, 1, "initialize", "{\"protocolVersion\":\"4\"}");
      readUntil(stdout, lines, "\"id\":1");
      send(stdin, 2, "provider.presets.list", "{}");
      readUntil(stdout, lines, "\"id\":2");
      send(stdin, 3, "provider.save", "{\"mode\":\"create\",\"draft\":" + draft + "}");
      readUntil(stdout, lines, "\"id\":3");
      send(stdin, 4, "provider.definitions.list", "{}");
      readUntil(stdout, lines, "\"id\":4");
      send(stdin, 5, "provider.delete", "{\"provider\":\"work\"}");
      readUntil(stdout, lines, "\"id\":5");
      send(stdin, 6, "shutdown", "{}");
      stdin.close();
      readUntil(stdout, lines, "\"id\":6");
    }
    boolean exited = process.waitFor(60, TimeUnit.SECONDS);

    // Assert
    assertThat(exited).isTrue();
    String output = String.join("\n", lines);
    assertThat(output)
        .contains("\"id\":\"deepseek\"", "\"keyHint\":\"9876\"", "\"source\":\"stored\"",
            "\"method\":\"provider.changed\"", "\"action\":\"deleted\"",
            "\"environmentRestored\":false")
        .doesNotContain("sk-native", "\"error\"");
    assertThat(Files.readString(err, StandardCharsets.UTF_8))
        .doesNotContain("MissingReflectionRegistrationError", "Exception");
  }

  @Test
  void serve_KnowledgeMethods_CreateIndexSearchExportAndImport() throws Exception {
    // Arrange
    stubEmbeddings();
    Path ports = Files.writeString(cwd.resolve("ports.md"), "Порт 7431\n",
        StandardCharsets.UTF_8);
    ProcessBuilder builder = new ProcessBuilder(BINARY.toString(), "serve", "--stdio");
    builder.environment().put("HARNESS_HOME", home.toString());
    builder.environment().put("HARNESS_OLLAMA_BASE_URL", ollama.baseUrl());
    Path err = home.resolve("serve-knowledge-stderr.txt");
    builder.redirectError(err.toFile());
    Process process = builder.start();
    // A request that dies on missing metadata gets no response: do not wait for it forever.
    CompletableFuture.delayedExecutor(60, TimeUnit.SECONDS).execute(process::destroyForcibly);
    List<String> lines = new ArrayList<>();
    String bundle = "\"path\":\"" + home.resolve("docs.zip") + "\"";
    List<List<String>> calls = List.of(
        List.of("initialize", "{\"protocolVersion\":\"4\"}"),
        List.of("knowledge.create", "{\"name\":\"docs\",\"sources\":[\"" + ports + "\"]}"),
        List.of("knowledge.index", "{\"collection\":\"docs\"}"),
        List.of("knowledge.search", "{\"query\":\"порт\"}"),
        List.of("knowledge.export", "{\"collection\":\"docs\"," + bundle + "}"),
        List.of("knowledge.import", "{" + bundle + "}"),
        List.of("knowledge.list", "{}"),
        List.of("shutdown", "{}"));

    // Act
    try (BufferedReader stdout = new BufferedReader(
        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
      OutputStream stdin = process.getOutputStream();
      for (int id = 1; id <= calls.size(); id++) {
        send(stdin, id, calls.get(id - 1).get(0), calls.get(id - 1).get(1));
        readUntil(stdout, lines, "\"id\":" + id + ",");
      }
      stdin.close();
    }
    boolean exited = process.waitFor(60, TimeUnit.SECONDS);

    // Assert
    assertThat(exited).isTrue();
    assertThat(String.join("\n", lines))
        .contains("\"method\":\"knowledge.progress\"", "\"method\":\"knowledge.changed\"",
            "Порт 7431", "\"reembedded\":false", "\"name\":\"docs-2\"")
        .doesNotContain("\"error\"");
    assertThat(Files.readString(err, StandardCharsets.UTF_8))
        .doesNotContain("MissingReflectionRegistrationError", "Exception");
  }

  private static void stubEmbeddings() {
    ollama.stubFor(post("/api/embed").willReturn(okJson(
        "{\"model\":\"qwen3-embedding:0.6b\",\"embeddings\":[[1,0,0,0]]}")));
  }

  private static void send(OutputStream stdin, int id, String method, String params)
      throws IOException {
    stdin.write(("{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"method\":\"" + method
        + "\",\"params\":" + params + "}\n").getBytes(StandardCharsets.UTF_8));
    stdin.flush();
  }

  private static void readUntil(BufferedReader stdout, List<String> lines, String marker)
      throws IOException {
    String line = stdout.readLine();
    while (line != null) {
      lines.add(line);
      if (line.contains(marker)) {
        return;
      }
      line = stdout.readLine();
    }
    throw new AssertionError("stdout ended before " + marker + ": " + lines);
  }

  private static String answer(String text) {
    return String.format(CHUNK, "\"content\":\"" + text + "\"", "\"done\":false")
        + String.format(CHUNK, "\"content\":\"\"", DONE);
  }

  private static String openAiChunk(String delta, String finishReason) {
    return "data: {\"id\":\"c1\",\"object\":\"chat.completion.chunk\",\"created\":1,"
        + "\"model\":\"local-model\",\"choices\":[{\"index\":0,\"delta\":" + delta
        + ",\"finish_reason\":" + (finishReason == null ? "null" : "\"" + finishReason + "\"")
        + "}]}\n\n";
  }

  private static ResponseDefinitionBuilder sse(String body) {
    return aResponse().withHeader("Content-Type", "text/event-stream").withBody(body);
  }

  private static ResponseDefinitionBuilder stream(String body) {
    return aResponse().withHeader("Content-Type", "application/x-ndjson").withBody(body);
  }

  private Result run(List<String> args, String stdin) {
    return run(args, stdin, Map.of());
  }

  private Result run(List<String> args, String stdin, Map<String, String> env) {
    List<String> command = new ArrayList<>();
    command.add(BINARY.toString());
    command.add("--cwd");
    command.add(cwd.toString());
    command.addAll(args);
    ProcessBuilder builder = new ProcessBuilder(command);
    builder.environment().put("HARNESS_HOME", home.toString());
    builder.environment().put("HARNESS_OLLAMA_BASE_URL", ollama.baseUrl());
    builder.environment().putAll(env);
    try {
      Path out = Files.createTempFile(home, "stdout", ".txt");
      Path err = Files.createTempFile(home, "stderr", ".txt");
      builder.redirectOutput(out.toFile()).redirectError(err.toFile());
      long startedAt = System.nanoTime();
      Process process = builder.start();
      process.getOutputStream().write(stdin.getBytes(StandardCharsets.UTF_8));
      process.getOutputStream().close();
      assertThat(process.waitFor(60, TimeUnit.SECONDS)).as("finished in time").isTrue();
      Duration elapsed = Duration.ofNanos(System.nanoTime() - startedAt);
      Result result = new Result(process.exitValue(),
          Files.readString(out, StandardCharsets.UTF_8),
          Files.readString(err, StandardCharsets.UTF_8), elapsed);
      assertThat(result.stdout() + result.stderr())
          .doesNotContain("MissingReflectionRegistrationError", "MissingResourceRegistration",
              "MissingJNIRegistration", "UnsupportedFeatureError", "Exception");
      return result;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  private record Result(int exitCode, String stdout, String stderr, Duration elapsed) {
  }
}
