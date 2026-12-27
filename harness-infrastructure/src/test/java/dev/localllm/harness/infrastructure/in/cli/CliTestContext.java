package dev.localllm.harness.infrastructure.in.cli;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.mapstruct.factory.Mappers;
import picocli.CommandLine;

import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.fixture.FakeAgentEnginePort;
import dev.localllm.harness.application.fixture.FakeApprovalPort;
import dev.localllm.harness.application.fixture.FakeChatModelPort;
import dev.localllm.harness.application.fixture.FakeDocumentSourcePort;
import dev.localllm.harness.application.fixture.FakeEmbeddingPort;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeModelCatalogPort;
import dev.localllm.harness.application.fixture.FakeProjectDirectoryPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.FakeRunningModelsPort;
import dev.localllm.harness.application.fixture.FakeSessionCatalogPort;
import dev.localllm.harness.application.fixture.FakeSubAgents;
import dev.localllm.harness.application.fixture.FakeToolExecutorPort;
import dev.localllm.harness.application.fixture.FakeToolCallInspectorPort;
import dev.localllm.harness.application.fixture.FixedContextBudgetPort;
import dev.localllm.harness.application.fixture.InMemoryAgentCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryPermissionSettingsPort;
import dev.localllm.harness.application.fixture.InMemoryAnswerFilePort;
import dev.localllm.harness.application.fixture.InMemoryConversationPort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeBundlePort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryMemoryPort;
import dev.localllm.harness.application.fixture.InMemorySessionSettingsPort;
import dev.localllm.harness.application.fixture.InMemorySessionTranscriptPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.fixture.InMemorySubAgentRecordPort;
import dev.localllm.harness.application.fixture.InMemoryVectorIndexPort;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.model.ContextPolicy;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderInfo;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.service.AddMemoryService;
import dev.localllm.harness.application.service.AgentCatalog;
import dev.localllm.harness.application.service.AgentEngineTurn;
import dev.localllm.harness.application.service.AgentLoopService;
import dev.localllm.harness.application.service.AgentParallelLimit;
import dev.localllm.harness.application.service.AgentValidator;
import dev.localllm.harness.application.service.CancelIndexingService;
import dev.localllm.harness.application.service.CancelTurnService;
import dev.localllm.harness.application.service.CompactSessionService;
import dev.localllm.harness.application.service.ContextMeter;
import dev.localllm.harness.application.service.ConversationCompactor;
import dev.localllm.harness.application.service.CreateCollectionService;
import dev.localllm.harness.application.service.DeleteCollectionService;
import dev.localllm.harness.application.service.DeleteMemoryService;
import dev.localllm.harness.application.service.ExpandSkillQueryService;
import dev.localllm.harness.application.service.ExportCollectionService;
import dev.localllm.harness.application.service.ExportMemoryService;
import dev.localllm.harness.application.service.ExportSessionService;
import dev.localllm.harness.application.service.GetContextUsageQueryService;
import dev.localllm.harness.application.service.ImportCollectionService;
import dev.localllm.harness.application.service.IndexCollectionService;
import dev.localllm.harness.application.service.InitProjectService;
import dev.localllm.harness.application.service.KnowledgeCatalog;
import dev.localllm.harness.application.service.KnowledgeIndexer;
import dev.localllm.harness.application.service.ListAgentsQueryService;
import dev.localllm.harness.application.service.ListCollectionsQueryService;
import dev.localllm.harness.application.service.ListInstructionsQueryService;
import dev.localllm.harness.application.service.ListMemoryQueryService;
import dev.localllm.harness.application.service.ListModelsQueryService;
import dev.localllm.harness.application.service.ListProvidersQueryService;
import dev.localllm.harness.application.service.ListRunningModelsQueryService;
import dev.localllm.harness.application.service.ListSessionsQueryService;
import dev.localllm.harness.application.service.ListSkillsQueryService;
import dev.localllm.harness.application.service.ListToolsQueryService;
import dev.localllm.harness.application.service.LocateProjectRulesQueryService;
import dev.localllm.harness.application.service.MemoryCatalog;
import dev.localllm.harness.application.service.PurgeSessionsService;
import dev.localllm.harness.application.service.ResumeSessionService;
import dev.localllm.harness.application.service.SaveAnswerService;
import dev.localllm.harness.application.service.SearchKnowledgeQueryService;
import dev.localllm.harness.application.service.SendMessageService;
import dev.localllm.harness.application.service.SessionRegistrar;
import dev.localllm.harness.application.service.StartSessionService;
import dev.localllm.harness.application.service.StopModelService;
import dev.localllm.harness.application.service.SwitchModelService;
import dev.localllm.harness.application.service.SwitchProviderService;
import dev.localllm.harness.application.service.SystemPromptBuilder;
import dev.localllm.harness.application.service.TextChunker;
import dev.localllm.harness.application.service.ToggleAgentAutostartService;
import dev.localllm.harness.application.service.ToggleKnowledgeService;
import dev.localllm.harness.application.service.ToggleMemoryService;
import dev.localllm.harness.application.service.ToggleThinkingService;
import dev.localllm.harness.application.service.ToolCallGuard;
import dev.localllm.harness.application.service.ToolLoop;
import dev.localllm.harness.application.service.TurnCancellation;
import dev.localllm.harness.application.service.TurnTools;
import dev.localllm.harness.application.service.UpdateCollectionService;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.TestTerminals;
import dev.localllm.harness.infrastructure.config.DisplayOptions;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.in.cli.handlers.AgentEngineErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.AnswerErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.CliErrorReporter;
import dev.localllm.harness.infrastructure.in.cli.handlers.ExportErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.FallbackErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.KnowledgeErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.LlmErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.MemoryErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.ModelErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.PicocliExceptionHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.ProjectErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.ProviderErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.SessionErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.SkillErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.ToolErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.mapper.KnowledgeCliMapper;
import dev.localllm.harness.infrastructure.in.cli.mapper.ProviderCliMapper;
import dev.localllm.harness.infrastructure.in.cli.mapper.ReplCliMapper;
import dev.localllm.harness.infrastructure.in.shared.FileMentionExpander;
import dev.localllm.harness.infrastructure.in.shared.SessionState;
import dev.localllm.harness.infrastructure.out.console.ConsoleTurnOutputAdapter;
import dev.localllm.harness.infrastructure.out.export.MarkdownMemoryAdapter;
import dev.localllm.harness.infrastructure.out.export.MarkdownTranscriptAdapter;

/**
 * CLI components wired to the real application services over in-memory port fakes.
 */
final class CliTestContext {

  static final Path CWD = Path.of("/work/project");
  static final ContextPolicy POLICY = new ContextPolicy(0.8, 0.25, 4.0);
  /** Two minutes before {@link FakeRunningModelsPort#QWEN} is unloaded. */
  static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-29T16:30:51Z"), ZoneOffset.UTC);

  final TestTerminals.Captured terminal = TestTerminals.interactive();
  final FakeChatModelPort chatModel = new FakeChatModelPort();
  final InMemoryConversationPort conversation = new InMemoryConversationPort();
  final InMemoryAnswerFilePort answerFiles = new InMemoryAnswerFilePort();
  final InMemoryMemoryPort memory = new InMemoryMemoryPort();
  private final MemoryCatalog memoryCatalog = memory.catalog();
  final FakeSessionCatalogPort catalog = new FakeSessionCatalogPort();
  final FakeSubAgents subAgents = new FakeSubAgents();
  final InMemorySessionSettingsPort sessionSettings = new InMemorySessionSettingsPort();
  final InMemorySubAgentRecordPort subAgentRecords = new InMemorySubAgentRecordPort();
  final InMemorySessionTranscriptPort transcripts =
      new InMemorySessionTranscriptPort(conversation);
  final FixedContextBudgetPort budget = new FixedContextBudgetPort(65536);
  final RecordingTurnOutputPort output = new RecordingTurnOutputPort();
  final FakeToolExecutorPort tools = new FakeToolExecutorPort(
      "read_file", "glob", "present_plan", "write_file")
      .withMcpTool("mcp__fs__list_directory", "fs");
  final TurnCancellation cancellation = new TurnCancellation();
  final DisplayOptions displayOptions = new DisplayOptions();
  final InMemoryKnowledgeCatalogPort knowledge = new InMemoryKnowledgeCatalogPort();
  final InMemoryVectorIndexPort vectors = new InMemoryVectorIndexPort();
  final FakeDocumentSourcePort documents = new FakeDocumentSourcePort();
  final FakeEmbeddingPort embedding = new FakeEmbeddingPort();
  FakeConsolePrompt prompt = FakeConsolePrompt.piped("");
  private final InMemoryKnowledgeBundlePort bundles = new InMemoryKnowledgeBundlePort();
  private final KnowledgeApplicationMapper knowledgeMapper =
      Mappers.getMapper(KnowledgeApplicationMapper.class);
  private final KnowledgeIndexer indexer = new KnowledgeIndexer(knowledge, vectors, documents,
      embedding, new TextChunker(), cancellation, output, knowledgeMapper);
  final FakeProviderCatalogPort providers;
  final List<ProviderDefinitionResult> definitions = new ArrayList<>();
  final FakeModelCatalogPort models =
      new FakeModelCatalogPort(FakeModelCatalogPort.QWEN, FakeModelCatalogPort.CODELLAMA)
          .withModels(ProviderId.ANTHROPIC, FakeModelCatalogPort.CLAUDE);
  final FakeRunningModelsPort runningModels =
      new FakeRunningModelsPort(FakeRunningModelsPort.QWEN);
  final ReplCliMapper mapper = Mappers.getMapper(ReplCliMapper.class);
  final CliErrorReporter reporter = new CliErrorReporter(
      List.of(new LlmErrorHandler(), new ModelErrorHandler(), new SessionErrorHandler(),
          new ToolErrorHandler(), new AnswerErrorHandler(), new ProviderErrorHandler(),
          new ExportErrorHandler(), new ProjectErrorHandler(), new MemoryErrorHandler(),
          new SkillErrorHandler(), new AgentEngineErrorHandler(), new KnowledgeErrorHandler(),
          new FallbackErrorHandler()),
      terminal.terminal());
  final HarnessProperties properties =
      TestProperties.create(Path.of("build/harness-home"), false);

  private final TurnApplicationMapper applicationMapper =
      Mappers.getMapper(TurnApplicationMapper.class);
  private final ContextMeter meter = new ContextMeter(budget, POLICY);
  private final FakeAgentEnginePort engine = new FakeAgentEnginePort();
  private final ConversationCompactor compactor =
      new ConversationCompactor(conversation, chatModel, meter);
  final FakeInstructionsPort instructions = new FakeInstructionsPort();
  final InMemoryAgentCatalogPort agents = new InMemoryAgentCatalogPort();
  final InMemorySkillCatalogPort skills = new InMemorySkillCatalogPort();
  private final SystemPromptBuilder promptBuilder =
      new SystemPromptBuilder(instructions, memoryCatalog, skills.catalog(),
          knowledge.catalog(),
          criteria -> List.of(), new PromptPolicy(8000, 4000, 4000, 4000));
  private final SessionRegistrar registrar = 
      new SessionRegistrar(catalog, sessionSettings, sessionSettings,
          Clock.systemUTC());

  /** Ollama is available, Anthropic has no API key. */
  CliTestContext() {
    this(FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.ANTHROPIC_UNAVAILABLE);
  }

  /**
   * Context with the given providers.
   *
   * @param providers providers of this run
   */
  CliTestContext(ProviderInfo... providers) {
    this.providers = new FakeProviderCatalogPort(providers);
  }

  SlashCommandDispatcher dispatcher() {
    return new SlashCommandDispatcher(sessionCommands(), modelCommands(), providerCommands(),
        agentCommands(), projectCommands(), memoryCommands(), knowledgeCommands(),
        agentCatalogCommands(), skillCommands(), reporter,
        terminal.terminal());
  }

  AgentCatalogSlashCommands agentCatalogCommands() {
    return new AgentCatalogSlashCommands(
        new ListAgentsQueryService(new AgentCatalog(agents, new FakeProjectDirectoryPort()),
            new AgentValidator(providers, skills.catalog()),
            Mappers.getMapper(AgentApplicationMapper.class)),
        new ToggleAgentAutostartService(
            catalog, sessionSettings, Mappers.getMapper(AgentApplicationMapper.class)),
        mapper, new AgentPrinter(terminal.terminal()), terminal.terminal());
  }

  SkillSlashCommands skillCommands() {
    return new SkillSlashCommands(new ListSkillsQueryService(skills.catalog(), applicationMapper),
        turnExecutor(), mapper, terminal.terminal());
  }

  KnowledgeSlashCommands knowledgeCommands() {
    return new KnowledgeSlashCommands(knowledgeCommand(),
        new ToggleKnowledgeService(catalog, sessionSettings, knowledgeMapper),
        new ListCollectionsQueryService(knowledge.catalog(), vectors, indexer, knowledgeMapper),
        new PicocliExceptionHandler(reporter), Mappers.getMapper(KnowledgeCliMapper.class),
        terminal.terminal());
  }

  KnowledgeCommand knowledgeCommand() {
    KnowledgeCatalog collections = knowledge.catalog();
    return new KnowledgeCommand(
        new ListCollectionsQueryService(collections, vectors, indexer, knowledgeMapper),
        new CreateCollectionService(collections, knowledge, documents, embedding,
            knowledgeMapper),
        new UpdateCollectionService(collections, knowledge, documents, vectors, indexer,
            knowledgeMapper),
        new DeleteCollectionService(collections, knowledge, vectors, indexer, knowledgeMapper),
        new IndexCollectionService(collections, indexer),
        new CancelIndexingService(collections, indexer),
        new SearchKnowledgeQueryService(collections, vectors, embedding, knowledgeMapper),
        new ExportCollectionService(collections, vectors, indexer, bundles, answerFiles, CLOCK,
            knowledgeMapper),
        new ImportCollectionService(collections, knowledge, vectors, embedding, bundles, indexer,
            knowledgeMapper),
        Mappers.getMapper(KnowledgeCliMapper.class), prompt, terminal.terminal());
  }

  MemorySlashCommands memoryCommands() {
    return new MemorySlashCommands(
        new ListMemoryQueryService(memoryCatalog, applicationMapper),
        new AddMemoryService(memoryCatalog, CLOCK, applicationMapper),
        new DeleteMemoryService(memoryCatalog, memory, applicationMapper),
        new ExportMemoryService(memoryCatalog, new MarkdownMemoryAdapter(), answerFiles, CLOCK,
            applicationMapper),
        new ToggleMemoryService(catalog, sessionSettings, applicationMapper),
        mapper, terminal.terminal());
  }

  ProjectSlashCommands projectCommands() {
    return new ProjectSlashCommands(
        new ListInstructionsQueryService(promptBuilder, applicationMapper), turnExecutor(),
        mapper, properties, terminal.terminal());
  }

  ProviderSlashCommands providerCommands() {
    return new ProviderSlashCommands(
        new ListProvidersQueryService(providers, applicationMapper),
        criteria -> List.copyOf(definitions), new ProviderTablePrinter(),
        Mappers.getMapper(ProviderCliMapper.class),
        new SwitchProviderService(providers, applicationMapper),
        new StartSessionService(applicationMapper),
        modelCommands(), mapper, terminal.terminal());
  }

  SessionSlashCommands sessionCommands() {
    return new SessionSlashCommands(
        new StartSessionService(applicationMapper),
        new ResumeSessionService(catalog, providers, sessionSettings,
            sessionSettings, applicationMapper),
        new ListSessionsQueryService(catalog, applicationMapper),
        new PurgeSessionsService(catalog, applicationMapper),
        new CompactSessionService(compactor, engineTurn(), applicationMapper),
        contextUsage(),
        new SaveAnswerService(conversation, answerFiles, CLOCK, applicationMapper),
        new ExportSessionService(catalog, transcripts, subAgentRecords,
            new MarkdownTranscriptAdapter(),
            answerFiles, memoryCatalog, CLOCK, applicationMapper),
        mapper, terminal.terminal());
  }

  private GetContextUsageQueryService contextUsage() {
    return new GetContextUsageQueryService(conversation, meter, promptBuilder, engineTurn(),
        applicationMapper);
  }

  SessionStatus sessionStatus() {
    return new SessionStatus(contextUsage(), mapper);
  }

  ModelSlashCommands modelCommands() {
    return new ModelSlashCommands(
        new SwitchModelService(models, providers, applicationMapper),
        new StopModelService(runningModels, applicationMapper),
        new ToggleThinkingService(models, providers, applicationMapper),
        new ListProvidersQueryService(providers, applicationMapper),
        modelListPrinter(), mapper, terminal.terminal());
  }

  ModelListPrinter modelListPrinter() {
    return new ModelListPrinter(
        new ListModelsQueryService(models, runningModels, applicationMapper),
        new ListRunningModelsQueryService(runningModels, applicationMapper),
        mapper, terminal.terminal(), CLOCK);
  }

  /** The command line as {@link PicocliRunner} builds it, with the subcommands. */
  CommandLine commandLine() {
    return new CommandLine(command())
        .addSubcommand(new ListModelsCommand(modelListPrinter(),
            new SwitchProviderService(providers, applicationMapper), mapper, properties))
        .addSubcommand(new RunningModelsCommand(modelListPrinter()))
        .setExecutionExceptionHandler(new PicocliExceptionHandler(reporter));
  }

  AgentSlashCommands agentCommands() {
    return new AgentSlashCommands(
        new ListToolsQueryService(tools, output, applicationMapper), mapper,
        terminal.terminal());
  }

  /**
   * Engine path of the turns: a provider of this run that drives the agent loop, such as
   * {@link FakeProviderCatalogPort#CLAUDE_CODE}, runs its turns in {@link #engine()}.
   */
  AgentEngineTurn engineTurn() {
    return new AgentEngineTurn(providers, engine, conversation, registrar,
        FakeApprovalPort.consentingGuard(tools, cancellation),
        output,
        promptBuilder, cancellation, applicationMapper);
  }

  FakeAgentEnginePort engine() {
    return engine;
  }

  /** Consents to every call, unless the test has prepared answers in {@link #prompt}. */
  TurnExecutor turnExecutor() {
    ConsoleTurnOutputAdapter console = new ConsoleTurnOutputAdapter(terminal.terminal(),
        TestProperties.create(Path.of("build/harness-home"), false), displayOptions);
    CliApprovalAdapter approvals =
        new CliApprovalAdapter(prompt, displayOptions, terminal.terminal(), console);
    ToolCallGuard guard = prompt.interactive()
        ? new ToolCallGuard(tools, new FakeToolCallInspectorPort(),
            new InMemoryPermissionSettingsPort(), approvals, cancellation, subAgents,
            agents.creator(), new AgentParallelLimit(4))
        : FakeApprovalPort.consentingGuard(tools, cancellation);
    ToolLoop toolLoop = new ToolLoop(conversation, registrar, chatModel, guard,
        output, compactor,
        promptBuilder, cancellation, new AgentPolicy(25, 2), applicationMapper);
    TurnTools turnTools = new TurnTools(tools, skills.catalog(),
            knowledge.catalog(), output,
            agents.tool());
    AgentEngineTurn engineTurn = engineTurn();
    AgentLoopService agent =
        new AgentLoopService(toolLoop, engineTurn, turnTools, applicationMapper);
    return new TurnExecutor(
        new SendMessageService(conversation, registrar, chatModel, output, compactor,
            promptBuilder, toolLoop, engineTurn, turnTools, applicationMapper),
        agent,
        new InitProjectService(instructions, new LocateProjectRulesQueryService(instructions),
            agent, applicationMapper),
        new ExpandSkillQueryService(skills.catalog(), applicationMapper),
        new CancelTurnService(chatModel, cancellation, new FakeAgentEnginePort()),
        approvals, console, sessionStatus(),
        mapper, new FileMentionExpander(), reporter, displayOptions, terminal.terminal());
  }

  HarnessCommand command() {
    return new HarnessCommand(
        new StartSessionService(applicationMapper),
        new ResumeSessionService(catalog, providers, sessionSettings,
            sessionSettings, applicationMapper),
        new SwitchModelService(models, providers, applicationMapper),
        new SwitchProviderService(providers, applicationMapper),
        mapper, turnExecutor(),
        new ReplRunner(terminal.terminal(), turnExecutor(), dispatcher(),
            sessionStatus(), properties),
        reporter, properties, displayOptions);
  }

  SessionState session() {
    SessionState session = new SessionState(FakeModelCatalogPort.QWEN.name(), true, CWD);
    session.startNew(SessionId.newId());
    session.setMode(session.defaultMode());
    return session;
  }
}
