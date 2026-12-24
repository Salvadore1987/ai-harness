package dev.localllm.harness.infrastructure.in.rpc;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.locks.LockSupport;

import org.jspecify.annotations.Nullable;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.fixture.FakeAgentEnginePort;
import dev.localllm.harness.application.fixture.FakeChatModelPort;
import dev.localllm.harness.application.fixture.FakeDocumentSourcePort;
import dev.localllm.harness.application.fixture.FakeEmbeddingPort;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeModelCatalogPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.FakeRunningModelsPort;
import dev.localllm.harness.application.fixture.FakeSessionCatalogPort;
import dev.localllm.harness.application.fixture.FakeSubAgents;
import dev.localllm.harness.application.fixture.FakeToolCallInspectorPort;
import dev.localllm.harness.application.fixture.FakeToolExecutorPort;
import dev.localllm.harness.application.fixture.FixedContextBudgetPort;
import dev.localllm.harness.application.fixture.InMemoryAgentCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryAnswerFilePort;
import dev.localllm.harness.application.fixture.InMemoryConversationPort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeBundlePort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryMemoryPort;
import dev.localllm.harness.application.fixture.InMemoryPermissionSettingsPort;
import dev.localllm.harness.application.fixture.InMemorySessionSettingsPort;
import dev.localllm.harness.application.fixture.InMemorySessionTranscriptPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.fixture.InMemorySubAgentRecordPort;
import dev.localllm.harness.application.fixture.InMemoryVectorIndexPort;
import dev.localllm.harness.application.fixture.WorkflowFixtures;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.model.ContextPolicy;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderInfo;
import dev.localllm.harness.application.port.out.ApprovalPort;
import dev.localllm.harness.application.service.AddMemoryService;
import dev.localllm.harness.application.service.AddSessionToKnowledgeService;
import dev.localllm.harness.application.service.AgentEngineTurn;
import dev.localllm.harness.application.service.AgentLoopService;
import dev.localllm.harness.application.service.AgentParallelLimit;
import dev.localllm.harness.application.service.AgentTurns;
import dev.localllm.harness.application.service.CancelIndexingService;
import dev.localllm.harness.application.service.CancelTurnService;
import dev.localllm.harness.application.service.CompactSessionService;
import dev.localllm.harness.application.service.ContextMeter;
import dev.localllm.harness.application.service.ConversationCompactor;
import dev.localllm.harness.application.service.CreateCollectionService;
import dev.localllm.harness.application.service.DeleteCollectionService;
import dev.localllm.harness.application.service.DeleteMemoryService;
import dev.localllm.harness.application.service.DeleteSessionService;
import dev.localllm.harness.application.service.ExpandSkillQueryService;
import dev.localllm.harness.application.service.ExportCollectionService;
import dev.localllm.harness.application.service.ExportMemoryService;
import dev.localllm.harness.application.service.ExportSessionService;
import dev.localllm.harness.application.service.GetContextUsageQueryService;
import dev.localllm.harness.application.service.GetSessionHistoryQueryService;
import dev.localllm.harness.application.service.ImportCollectionService;
import dev.localllm.harness.application.service.IndexCollectionService;
import dev.localllm.harness.application.service.InitProjectService;
import dev.localllm.harness.application.service.KnowledgeCatalog;
import dev.localllm.harness.application.service.KnowledgeIndexer;
import dev.localllm.harness.application.service.ListCollectionsQueryService;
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
import dev.localllm.harness.application.service.ToggleKnowledgeService;
import dev.localllm.harness.application.service.ToggleMemoryService;
import dev.localllm.harness.application.service.ToggleThinkingService;
import dev.localllm.harness.application.service.ToolCallGuard;
import dev.localllm.harness.application.service.ToolLoop;
import dev.localllm.harness.application.service.TurnCancellation;
import dev.localllm.harness.application.service.TurnTools;
import dev.localllm.harness.application.service.UpdateCollectionService;
import dev.localllm.harness.application.service.UpdateMemoryService;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.TestTerminals;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.config.RpcConfig;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcRequest;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcAgentEngineErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcAgentErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcErrorReporter;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcFallbackErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcKnowledgeErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcLlmErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcMemoryErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcModelErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcProjectErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcProtocolErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcProviderErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcSessionErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcSkillErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcEnvelopeMapper;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcKnowledgeMapper;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcNotificationMapper;
import dev.localllm.harness.infrastructure.in.rpc.method.AnswerSaveMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.ApprovalRespondMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.ContextUsageMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.InitializeMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.KnowledgeAddSessionMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.KnowledgeCancelMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.KnowledgeCreateMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.KnowledgeDeleteMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.KnowledgeExportMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.KnowledgeImportMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.KnowledgeIndexMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.KnowledgeListMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.KnowledgeSearchMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.KnowledgeToggleMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.KnowledgeUpdateMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.MemoryAddMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.MemoryDeleteMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.MemoryExportMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.MemoryListMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.MemoryToggleMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.MemoryUpdateMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.ModeSetMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.ModelListMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.ModelRunningMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.ModelStopMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.ModelSwitchMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.ProjectInitMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.ProviderListMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.ProviderSwitchMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.SessionCompactMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.SessionDeleteMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.SessionExportMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.SessionHistoryMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.SessionListMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.SessionPurgeMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.SessionResumeMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.SessionStartMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.ShutdownMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.SkillsListMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.ThinkingToggleMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.ToolsListMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.TurnCancelMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.TurnSendMethod;
import dev.localllm.harness.infrastructure.in.shared.FileMentionExpander;
import dev.localllm.harness.infrastructure.out.export.MarkdownMemoryAdapter;
import dev.localllm.harness.infrastructure.out.export.MarkdownTranscriptAdapter;
import dev.localllm.harness.infrastructure.out.mcp.McpStartupReporter;

import dev.localllm.harness.application.service.AgentCatalog;
import dev.localllm.harness.application.service.AgentValidator;
import dev.localllm.harness.application.service.DeleteAgentService;
import dev.localllm.harness.application.service.DescribeAgentsQueryService;
import dev.localllm.harness.application.service.ExportAgentService;
import dev.localllm.harness.application.service.GetAgentQueryService;
import dev.localllm.harness.application.service.GetSubAgentHistoryQueryService;
import dev.localllm.harness.application.service.ListAgentsQueryService;
import dev.localllm.harness.application.service.PreviewAgentImportQueryService;
import dev.localllm.harness.application.service.SaveAgentService;
import dev.localllm.harness.application.service.SetAgentParallelService;
import dev.localllm.harness.application.service.ToggleAgentAutostartService;
import dev.localllm.harness.application.service.ValidateAgentQueryService;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcAgentCatalogErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcAgentMapper;
import dev.localllm.harness.infrastructure.in.rpc.method.AgentAutostartToggleMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.AgentDeleteMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.AgentDocMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.AgentExportMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.AgentGetMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.AgentImportPreviewMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.AgentListMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.AgentParallelSetMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.AgentSaveMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.AgentValidateMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.SessionAgentHistoryMethod;
import dev.localllm.harness.infrastructure.out.agents.AgentFileAdapter;
import dev.localllm.harness.infrastructure.out.agents.AgentFileParser;
import dev.localllm.harness.infrastructure.out.agents.mapper.AgentFileMapper;
import dev.localllm.harness.infrastructure.out.export.MarkdownAgentsAdapter;
import dev.localllm.harness.infrastructure.out.file.AnswerFileAdapter;
import dev.localllm.harness.application.fixture.FakeProjectDirectoryPort;
import dev.localllm.harness.application.fixture.InMemoryWorkflowCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryWorkflowRunPort;
import dev.localllm.harness.application.mapper.WorkflowApplicationMapper;
import dev.localllm.harness.application.service.CancelWorkflowRunService;
import dev.localllm.harness.application.service.DecideWorkflowNodeService;
import dev.localllm.harness.application.service.DeleteWorkflowRunService;
import dev.localllm.harness.application.service.DeleteWorkflowService;
import dev.localllm.harness.application.service.ExecuteWorkflowRunService;
import dev.localllm.harness.application.service.GetWorkflowQueryService;
import dev.localllm.harness.application.service.GetWorkflowRunQueryService;
import dev.localllm.harness.application.service.ListWorkflowRunsQueryService;
import dev.localllm.harness.application.service.ListWorkflowsQueryService;
import dev.localllm.harness.application.service.NodeExecutor;
import dev.localllm.harness.application.service.ResumeWorkflowRunService;
import dev.localllm.harness.application.service.SaveWorkflowService;
import dev.localllm.harness.application.service.StartWorkflowRunService;
import dev.localllm.harness.application.service.ValidateWorkflowQueryService;
import dev.localllm.harness.application.service.WorkflowCatalog;
import dev.localllm.harness.application.service.WorkflowPreflight;
import dev.localllm.harness.application.service.WorkflowRunSlot;
import dev.localllm.harness.application.service.WorkflowRunner;
import dev.localllm.harness.application.service.WorkflowValidator;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcWorkflowErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcWorkflowMapper;
import dev.localllm.harness.infrastructure.in.rpc.method.WorkflowDeleteMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.WorkflowGetMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.WorkflowListMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.WorkflowRunCancelMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.WorkflowRunDecideMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.WorkflowRunDeleteMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.WorkflowRunGetMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.WorkflowRunListMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.WorkflowRunResumeMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.WorkflowRunStartMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.WorkflowSaveMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.WorkflowValidateMethod;
import dev.localllm.harness.infrastructure.out.workflow.LogWorkflowOutputAdapter;

/**
 * RPC adapter wired to the real application services over in-memory port fakes.
 */
final class RpcTestContext {

  static final String INITIALIZE =
      "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\","
          + "\"params\":{\"protocolVersion\":\"4.2\",\"client\":\"test\"}}";
  static final String SHUTDOWN = "{\"jsonrpc\":\"2.0\",\"id\":99,\"method\":\"shutdown\"}";
  static final ContextPolicy POLICY = new ContextPolicy(0.8, 0.25, 4.0);
  static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-29T16:30:51Z"), ZoneOffset.UTC);

  final JsonMapper jsonMapper = new RpcConfig().rpcJsonMapper();
  final HarnessProperties properties = TestProperties.create(Path.of("build/harness-home"), false);
  final RpcConnection connection = new RpcConnection(properties);
  final RpcMapper mapper = Mappers.getMapper(RpcMapper.class);
  final RpcEnvelopeMapper envelopes = Mappers.getMapper(RpcEnvelopeMapper.class);
  final RpcErrorReporter errorReporter = new RpcErrorReporter(
      List.of(new RpcProtocolErrorHandler(), new RpcLlmErrorHandler(), new RpcModelErrorHandler(),
          new RpcSessionErrorHandler(), new RpcAgentErrorHandler(), new RpcProviderErrorHandler(),
          new RpcProjectErrorHandler(), new RpcMemoryErrorHandler(), new RpcSkillErrorHandler(),
          new RpcAgentEngineErrorHandler(), new RpcKnowledgeErrorHandler(),
          new RpcWorkflowErrorHandler(), new RpcAgentCatalogErrorHandler(),
          new RpcFallbackErrorHandler()),
      envelopes);
  final FakeProviderCatalogPort providers;
  final FakeModelCatalogPort models =
      new FakeModelCatalogPort(FakeModelCatalogPort.QWEN, FakeModelCatalogPort.CODELLAMA)
          .withModels(ProviderId.ANTHROPIC, FakeModelCatalogPort.CLAUDE);
  final FakeRunningModelsPort runningModels =
      new FakeRunningModelsPort(FakeRunningModelsPort.QWEN);
  final FakeSessionCatalogPort catalog = new FakeSessionCatalogPort();
  final InMemoryConversationPort conversation = new InMemoryConversationPort();
  final InMemoryAnswerFilePort answerFiles = new InMemoryAnswerFilePort();
  final InMemoryMemoryPort memory = new InMemoryMemoryPort();
  final InMemorySessionSettingsPort sessionSettings = new InMemorySessionSettingsPort();
  private final MemoryCatalog memoryCatalog = memory.catalog();
  final FakeChatModelPort chatModel = new FakeChatModelPort();
  final FakeToolExecutorPort tools =
      new FakeToolExecutorPort("read_file", "glob", ApprovalPort.PRESENT_PLAN_TOOL)
      .withMcpTool("mcp__fs__list_directory", "fs");
  final McpStartupReporter mcpReporter =
      new McpStartupReporter(TestTerminals.dumb().terminal());
  /** Notifications written by the harness, one per line. */
  final ByteArrayOutputStream notifications = new ByteArrayOutputStream();
  final NdjsonWriter writer = new NdjsonWriter(jsonMapper);
  final RpcNotificationMapper notificationMapper =
      Mappers.getMapper(RpcNotificationMapper.class);
  final RpcNotifier notifier = new RpcNotifier(writer, envelopes, notificationMapper);
  final RpcTurnOutputAdapter turnOutput =
      new RpcTurnOutputAdapter(connection, notifier, notificationMapper);

  private final TurnApplicationMapper applicationMapper =
      Mappers.getMapper(TurnApplicationMapper.class);
  private final ContextMeter meter = new ContextMeter(new FixedContextBudgetPort(65536), POLICY);
  private final ConversationCompactor compactor =
      new ConversationCompactor(conversation, chatModel, meter);
  final InMemoryKnowledgeCatalogPort knowledge = new InMemoryKnowledgeCatalogPort();
  final InMemoryVectorIndexPort vectors = new InMemoryVectorIndexPort();
  final FakeDocumentSourcePort documents = new FakeDocumentSourcePort();
  final FakeEmbeddingPort embedding = new FakeEmbeddingPort();
  final RpcKnowledge rpcKnowledge = new RpcKnowledge(connection, notifier, notificationMapper);
  final FakeInstructionsPort instructions = new FakeInstructionsPort();
  final InMemorySkillCatalogPort skills = new InMemorySkillCatalogPort();
  private final SystemPromptBuilder promptBuilder =
      new SystemPromptBuilder(instructions, memoryCatalog, skills.catalog(),
          knowledge.catalog(),
          criteria -> List.of(), new PromptPolicy(8000, 4000, 4000, 4000));
  private final TurnCancellation cancellation = new TurnCancellation();
  private final SessionRegistrar registrar = 
      new SessionRegistrar(catalog, sessionSettings, sessionSettings,
          Clock.systemUTC());
  final RpcApprovalAdapter approvals =
      new RpcApprovalAdapter(connection, notifier, notificationMapper, mapper);
  final FakeSubAgents subAgents = new FakeSubAgents();
  final InMemoryAgentCatalogPort agents = new InMemoryAgentCatalogPort();
  final InMemorySubAgentRecordPort agentRecords = new InMemorySubAgentRecordPort();
  final AgentParallelLimit agentLimit = new AgentParallelLimit(4);
  private final ToolCallGuard guard = new ToolCallGuard(tools, new FakeToolCallInspectorPort(),
      new InMemoryPermissionSettingsPort(), approvals, cancellation, subAgents,
      agents.creator(), agentLimit);
  private final ToolLoop toolLoop = new ToolLoop(conversation, registrar, chatModel,
      guard,
      turnOutput, compactor, promptBuilder, cancellation, new AgentPolicy(25, 2),
      applicationMapper);
  private final TurnTools turnTools = new TurnTools(tools, skills.catalog(),
            knowledge.catalog(), turnOutput,
            agents.tool());
  private final AgentEngineTurn engineTurn = new AgentEngineTurn(
      new FakeProviderCatalogPort(), new FakeAgentEnginePort(),
      conversation, registrar,
          guard,
          turnOutput, promptBuilder, cancellation,
      applicationMapper);
  private final AgentLoopService agent =
      new AgentLoopService(toolLoop, engineTurn, turnTools, applicationMapper);
  private final LocateProjectRulesQueryService locateRules =
      new LocateProjectRulesQueryService(instructions);
  private final InitProjectService initProject =
      new InitProjectService(instructions, locateRules, agent, applicationMapper);
  final InMemoryWorkflowCatalogPort workflowFiles = new InMemoryWorkflowCatalogPort();
  final InMemoryWorkflowRunPort workflowRuns = new InMemoryWorkflowRunPort();
  private final WorkflowApplicationMapper workflowMapper =
      Mappers.getMapper(WorkflowApplicationMapper.class);
  private final RpcWorkflowMapper rpcWorkflowMapper = Mappers.getMapper(RpcWorkflowMapper.class);
  final RpcWorkflowOutputAdapter workflowOutput = new RpcWorkflowOutputAdapter(connection, notifier,
      rpcWorkflowMapper, new LogWorkflowOutputAdapter());
  private final WorkflowRunSlot workflowSlot = new WorkflowRunSlot(workflowRuns, chatModel,
      new FakeAgentEnginePort(), cancellation);
  private @Nullable RpcWorkflowRuns rpcWorkflowRuns;
  private @Nullable RpcTurns turns;
  private @Nullable RpcDispatcher dispatcher;
  private int nextId = 100;

  /** Ollama is available, Anthropic has no API key. */
  RpcTestContext() {
    this(FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.ANTHROPIC_UNAVAILABLE);
  }

  /**
   * Context with the given providers.
   *
   * @param providers providers of this run
   */
  RpcTestContext(ProviderInfo... providers) {
    this.providers = new FakeProviderCatalogPort(providers);
    writer.attach(notifications);
  }

  RpcTurns turns() {
    RpcTurns current = turns;
    if (current == null) {
      current = new RpcTurns(connection,
          new SendMessageService(conversation, registrar, chatModel, turnOutput, compactor,
              promptBuilder, toolLoop, engineTurn, turnTools, applicationMapper),
          agent, initProject,
          new ExpandSkillQueryService(skills.catalog(), applicationMapper),
          new CancelTurnService(chatModel, cancellation, new FakeAgentEnginePort()),
          new FileMentionExpander(), turnOutput, notifier, notificationMapper, errorReporter,
          mapper);
      turns = current;
    }
    return current;
  }

  RpcWorkflowRuns workflowRuns() {
    RpcWorkflowRuns current = rpcWorkflowRuns;
    if (current == null) {
      NodeExecutor executor = WorkflowFixtures.nodeExecutor(new AgentTurns(
          new FakeToolCallInspectorPort(), new InMemoryPermissionSettingsPort(),
          chatModel,
          new FakeAgentEnginePort(),
          providers,
          meter,
          promptBuilder,
          new AgentPolicy(25, 2),
          Clock.systemUTC(),
          applicationMapper),
          tools, agents);
      WorkflowRunner runner = new WorkflowRunner(workflowSlot, executor, workflowRuns,
          workflowOutput, Clock.systemUTC());
      current = new RpcWorkflowRuns(connection,
          new ExecuteWorkflowRunService(runner, workflowMapper),
          new CancelWorkflowRunService(workflowSlot, workflowRuns, Clock.systemUTC()),
          workflowOutput, notifier, errorReporter, rpcWorkflowMapper);
      rpcWorkflowRuns = current;
    }
    return current;
  }

  RpcDispatcher dispatcher() {
    RpcDispatcher current = dispatcher;
    if (current == null) {
      current = new RpcDispatcher(methods(), connection, errorReporter, envelopes, jsonMapper);
      dispatcher = current;
    }
    return current;
  }

  private List<RpcMethod> methods() {
    RpcSessionSettings settings =
        new RpcSessionSettings(new SwitchModelService(models, providers, applicationMapper),
            mapper, properties);
    StartSessionService start = new StartSessionService(applicationMapper);
    SwitchProviderService switchProvider = new SwitchProviderService(providers, applicationMapper);
    ListProvidersQueryService listProviders =
        new ListProvidersQueryService(providers, applicationMapper);
    List<RpcMethod> methods = new ArrayList<>(knowledgeMethods());
    methods.addAll(workflowMethods());
    methods.addAll(agentMethods());
    methods.addAll(List.of(
        new InitializeMethod(listProviders, connection, mapper, properties, mcpReporter,
            new RpcMcpStatusListener(notifier, notificationMapper)),
        new ShutdownMethod(turns(), workflowRuns()),
        new TurnSendMethod(turns(), mapper),
        new ProjectInitMethod(connection, turns(), locateRules, initProject, mapper),
        new TurnCancelMethod(turns(), mapper),
        new ApprovalRespondMethod(approvals, mapper),
        new SessionStartMethod(start, switchProvider, settings, connection, mapper),
        new SessionResumeMethod(new ResumeSessionService(catalog, providers, sessionSettings,
            sessionSettings, applicationMapper),
            settings, connection, mapper),
        new SessionListMethod(
            new ListSessionsQueryService(catalog, applicationMapper), connection, mapper),
        new SessionHistoryMethod(
            new GetSessionHistoryQueryService(catalog, conversation, applicationMapper), mapper),
        new SessionPurgeMethod(
            new PurgeSessionsService(catalog, applicationMapper), connection, mapper),
        new SessionDeleteMethod(new DeleteSessionService(catalog), connection, mapper),
        new SessionCompactMethod(
            new CompactSessionService(compactor, engineTurn, applicationMapper),
            connection, mapper),
        new ProviderListMethod(listProviders, connection, mapper),
        new ProviderSwitchMethod(switchProvider, start, settings, connection, mapper),
        new ModelListMethod(
            new ListModelsQueryService(models, runningModels, applicationMapper),
            connection, mapper),
        new ModelSwitchMethod(settings, connection, mapper),
        new ModelRunningMethod(
            new ListRunningModelsQueryService(runningModels, applicationMapper),
            connection, mapper),
        new ModelStopMethod(
            new StopModelService(runningModels, applicationMapper), connection, mapper),
        new ThinkingToggleMethod(
            new ToggleThinkingService(models, providers, applicationMapper), connection, mapper),
        new ModeSetMethod(settings, connection, mapper),
        new ToolsListMethod(
            new ListToolsQueryService(tools, turnOutput, applicationMapper), mapper),
        new ContextUsageMethod(
            new GetContextUsageQueryService(conversation, meter, promptBuilder, engineTurn,
                applicationMapper),
            connection, mapper),
        new AnswerSaveMethod(
            new SaveAnswerService(conversation, answerFiles, CLOCK, applicationMapper),
            connection, mapper),
        new SessionExportMethod(
            new ExportSessionService(catalog, new InMemorySessionTranscriptPort(conversation),
                agentRecords, new MarkdownTranscriptAdapter(), answerFiles,
                memoryCatalog, CLOCK, applicationMapper),
            connection, mapper),
        new MemoryListMethod(new ListMemoryQueryService(memoryCatalog, applicationMapper),
            connection, mapper),
        new SkillsListMethod(new ListSkillsQueryService(skills.catalog(), applicationMapper),
            mapper),
        new MemoryAddMethod(
            new AddMemoryService(memoryCatalog, CLOCK, applicationMapper), connection,
            mapper),
        new MemoryUpdateMethod(
            new UpdateMemoryService(memoryCatalog, CLOCK, applicationMapper), mapper),
        new MemoryDeleteMethod(
            new DeleteMemoryService(memoryCatalog, memory, applicationMapper), mapper),
        new MemoryExportMethod(new ExportMemoryService(memoryCatalog,
            new MarkdownMemoryAdapter(), answerFiles, CLOCK, applicationMapper), connection,
            mapper),
        new MemoryToggleMethod(
            new ToggleMemoryService(catalog, sessionSettings, applicationMapper), connection,
            mapper)));
    return methods;
  }

  private List<RpcMethod> knowledgeMethods() {
    KnowledgeApplicationMapper results = Mappers.getMapper(KnowledgeApplicationMapper.class);
    RpcKnowledgeMapper wire = Mappers.getMapper(RpcKnowledgeMapper.class);
    KnowledgeCatalog collections = knowledge.catalog();
    InMemoryKnowledgeBundlePort bundles = new InMemoryKnowledgeBundlePort();
    KnowledgeIndexer indexer = new KnowledgeIndexer(knowledge, vectors, documents, embedding,
        new TextChunker(), cancellation, turnOutput, results);
    return List.of(
        new KnowledgeListMethod(
            new ListCollectionsQueryService(collections, vectors, indexer, results), wire),
        new KnowledgeCreateMethod(new CreateCollectionService(
            collections, knowledge, documents, embedding, results), rpcKnowledge, wire),
        new KnowledgeUpdateMethod(new UpdateCollectionService(
            collections, knowledge, documents, vectors, indexer, results), rpcKnowledge, wire),
        new KnowledgeDeleteMethod(new DeleteCollectionService(
            collections, knowledge, vectors, indexer, results), rpcKnowledge, wire),
        new KnowledgeIndexMethod(
            new IndexCollectionService(collections, indexer), rpcKnowledge, wire),
        new KnowledgeCancelMethod(
            new CancelIndexingService(collections, indexer), rpcKnowledge, wire),
        new KnowledgeSearchMethod(new SearchKnowledgeQueryService(
            collections, vectors, embedding, results), rpcKnowledge, wire),
        new KnowledgeExportMethod(new ExportCollectionService(collections, vectors, indexer,
            bundles, answerFiles, CLOCK, results), rpcKnowledge, wire),
        new KnowledgeImportMethod(new ImportCollectionService(collections, knowledge, vectors,
            embedding, bundles, indexer, results), rpcKnowledge, wire),
        new KnowledgeToggleMethod(
            new ToggleKnowledgeService(catalog, sessionSettings, results), connection, wire),
        new KnowledgeAddSessionMethod(new AddSessionToKnowledgeService(knowledge,
            new InMemorySessionTranscriptPort(conversation), embedding, indexer),
            rpcKnowledge, connection, mapper, wire));
  }

  private List<RpcMethod> agentMethods() {
    RpcAgentMapper wire = Mappers.getMapper(RpcAgentMapper.class);
    AgentApplicationMapper results = Mappers.getMapper(AgentApplicationMapper.class);
    AgentCatalog agentCatalog = new AgentCatalog(agents, new FakeProjectDirectoryPort());
    AgentValidator validator = new AgentValidator(providers, skills.catalog());
    AgentFileMapper fileMapper = Mappers.getMapper(AgentFileMapper.class);
    AgentFileAdapter files = new AgentFileAdapter(new AgentFileParser(fileMapper));
    return List.of(
        new AgentListMethod(new ListAgentsQueryService(agentCatalog, validator, results), wire),
        new AgentGetMethod(new GetAgentQueryService(agentCatalog, agents, validator,
            new WorkflowCatalog(new FakeProjectDirectoryPort()), workflowFiles, results), wire),
        new AgentValidateMethod(new ValidateAgentQueryService(validator), wire),
        new AgentSaveMethod(
            new SaveAgentService(agentCatalog, agents, validator, results), wire),
        new AgentDeleteMethod(new DeleteAgentService(agentCatalog, agents), wire),
        new AgentExportMethod(new ExportAgentService(agentCatalog, agents, files, providers,
            new AnswerFileAdapter(), results), wire),
        new AgentDocMethod(new DescribeAgentsQueryService(agentCatalog, validator,
            new FakeProjectDirectoryPort(), new MarkdownAgentsAdapter(fileMapper),
            new AnswerFileAdapter(), CLOCK, results), wire),
        new AgentImportPreviewMethod(new PreviewAgentImportQueryService(files, agentCatalog,
            validator, providers, results), wire),
        new AgentParallelSetMethod(new SetAgentParallelService(agentLimit), wire),
        new AgentAutostartToggleMethod(
            new ToggleAgentAutostartService(catalog, sessionSettings, results), connection, wire),
        new SessionAgentHistoryMethod(
            new GetSubAgentHistoryQueryService(agentRecords, applicationMapper), mapper));
  }

  private List<RpcMethod> workflowMethods() {
    WorkflowCatalog workflows = new WorkflowCatalog(new FakeProjectDirectoryPort());
    WorkflowValidator validator = WorkflowFixtures.validator(agents);
    WorkflowPreflight preflight = new WorkflowPreflight(validator, providers, models, tools,
        knowledge.catalog(), Mappers.getMapper(AgentApplicationMapper.class));
    return List.of(
        new WorkflowListMethod(new ListWorkflowsQueryService(workflows, workflowFiles, validator,
            workflowMapper), rpcWorkflowMapper),
        new WorkflowGetMethod(new GetWorkflowQueryService(workflows, workflowFiles, validator,
            workflowMapper), rpcWorkflowMapper),
        new WorkflowValidateMethod(new ValidateWorkflowQueryService(validator),
            rpcWorkflowMapper),
        new WorkflowSaveMethod(new SaveWorkflowService(workflows, workflowFiles, validator,
            workflowMapper), rpcWorkflowMapper),
        new WorkflowDeleteMethod(new DeleteWorkflowService(workflows, workflowFiles),
            rpcWorkflowMapper),
        new WorkflowRunStartMethod(new StartWorkflowRunService(workflows, workflowFiles,
            preflight, workflowSlot, Clock.systemUTC()), workflowRuns(), rpcWorkflowMapper),
        new WorkflowRunResumeMethod(new ResumeWorkflowRunService(workflows, workflowFiles,
            preflight, workflowSlot), workflowRuns(), rpcWorkflowMapper),
        new WorkflowRunDecideMethod(new DecideWorkflowNodeService(workflowSlot,
            Clock.systemUTC()), workflowRuns(), rpcWorkflowMapper),
        new WorkflowRunCancelMethod(workflowRuns(), rpcWorkflowMapper),
        new WorkflowRunListMethod(new ListWorkflowRunsQueryService(workflowRuns, workflowMapper),
            rpcWorkflowMapper),
        new WorkflowRunGetMethod(new GetWorkflowRunQueryService(workflowRuns), connection,
            rpcWorkflowMapper),
        new WorkflowRunDeleteMethod(new DeleteWorkflowRunService(workflowRuns),
            rpcWorkflowMapper));
  }

  RpcServer server() {
    return new RpcServer(dispatcher(), writer, turns(), workflowRuns(), rpcKnowledge);
  }

  /**
   * Initializes the client, as the reading thread would.
   *
   * @return this context
   */
  RpcTestContext initialized() {
    RpcRequest request = dispatcher().parse(INITIALIZE);
    dispatcher().afterResponse(request, dispatcher().execute(request));
    return this;
  }

  /**
   * Runs one request through the dispatcher on the calling thread, so calls run in order.
   *
   * @param method method name
   * @param params params object as JSON, {@code null} for none
   * @return the response as JSON
   */
  JsonNode call(String method, @Nullable String params) {
    String line = "{\"jsonrpc\":\"2.0\",\"id\":" + nextId++ + ",\"method\":\"" + method + "\""
        + (params == null ? "" : ",\"params\":" + params) + "}";
    RpcRequest request = dispatcher().parse(line);
    Object response = dispatcher().execute(request);
    dispatcher().afterResponse(request, response);
    return jsonMapper.valueToTree(response);
  }

  /**
   * Runs one request and returns its result, failing on an error response.
   *
   * @param method method name
   * @param params params object as JSON, {@code null} for none
   * @return the {@code result} member
   */
  JsonNode result(String method, @Nullable String params) {
    JsonNode response = call(method, params);
    if (!response.has("result")) {
      throw new AssertionError(method + " failed: " + response);
    }
    return response.path("result");
  }

  /**
   * Runs one request that must fail and returns its error.
   *
   * @param method method name
   * @param params params object as JSON, {@code null} for none
   * @return the {@code error} member
   */
  JsonNode error(String method, @Nullable String params) {
    JsonNode response = call(method, params);
    if (!response.has("error")) {
      throw new AssertionError(method + " did not fail: " + response);
    }
    return response.path("error");
  }

  /**
   * Notifications written so far, oldest first.
   *
   * @return notifications as JSON
   */
  List<JsonNode> notifications() {
    synchronized (writer) {
      return notifications.toString(StandardCharsets.UTF_8).lines()
          .map(jsonMapper::readTree)
          .toList();
    }
  }

  /**
   * Notifications of one method, oldest first.
   *
   * @param method notification name
   * @return their params
   */
  List<JsonNode> notifications(String method) {
    return notifications().stream()
        .filter(message -> method.equals(message.path("method").asString()))
        .map(message -> message.path("params"))
        .toList();
  }

  /**
   * Waits until a notification of one of the methods arrives.
   *
   * @param methods notification names
   * @return params of the first such notification
   */
  JsonNode await(String... methods) {
    long deadline = System.nanoTime() + 5_000_000_000L;
    while (System.nanoTime() < deadline) {
      Optional<JsonNode> found = notifications().stream()
          .filter(message -> List.of(methods).contains(message.path("method").asString()))
          .map(message -> message.path("params"))
          .findFirst();
      if (found.isPresent()) {
        return found.get();
      }
      LockSupport.parkNanos(10_000_000L);
    }
    throw new AssertionError("No " + List.of(methods) + " in " + notifications());
  }

  /**
   * Feeds the lines to a server and collects what it wrote.
   *
   * @param lines requests, one per line
   * @return exit code and every written line parsed as JSON
   */
  Session serve(String... lines) {
    String input = String.join("\n", lines) + "\n";
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    RpcServer server = server();
    int exitCode = server.serve(
        new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)), output);
    List<JsonNode> messages = output.toString(StandardCharsets.UTF_8).lines()
        .map(jsonMapper::readTree)
        .toList();
    return new Session(exitCode, messages);
  }

  /**
   * JSON text of a path, for params.
   *
   * @param path path
   * @return quoted, escaped path
   */
  String json(Path path) {
    return jsonMapper.writeValueAsString(path.toString());
  }

  /**
   * Outcome of one served session.
   *
   * @param exitCode value returned by the server
   * @param messages written messages in order
   */
  record Session(int exitCode, List<JsonNode> messages) {

    JsonNode response(int id) {
      return messages.stream()
          .filter(message -> message.path("id").asInt(-1) == id)
          .findFirst()
          .orElseThrow(() -> new AssertionError("No response with id " + id + ": " + messages));
    }
  }
}
