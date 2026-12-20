package dev.localllm.harness.bootstrap.config;

import java.nio.file.Path;
import java.time.Clock;
import java.util.concurrent.CompletableFuture;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.model.ApprovalDecision;
import dev.localllm.harness.application.model.ContextPolicy;
import dev.localllm.harness.application.model.PermissionRule;
import dev.localllm.harness.application.model.PermissionRules;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.port.in.AddMemoryUseCase;
import dev.localllm.harness.application.port.in.AddSessionToKnowledgeUseCase;
import dev.localllm.harness.application.port.in.CancelIndexingUseCase;
import dev.localllm.harness.application.port.in.CancelTurnUseCase;
import dev.localllm.harness.application.port.in.CompactSessionUseCase;
import dev.localllm.harness.application.port.in.CreateCollectionUseCase;
import dev.localllm.harness.application.port.in.DeleteCollectionUseCase;
import dev.localllm.harness.application.port.in.DeleteMemoryUseCase;
import dev.localllm.harness.application.port.in.DeleteSessionUseCase;
import dev.localllm.harness.application.port.in.ExpandSkillQuery;
import dev.localllm.harness.application.port.in.ExportCollectionUseCase;
import dev.localllm.harness.application.port.in.ExportMemoryUseCase;
import dev.localllm.harness.application.port.in.ExportSessionUseCase;
import dev.localllm.harness.application.port.in.ForgetModelMemoryUseCase;
import dev.localllm.harness.application.port.in.GetContextUsageQuery;
import dev.localllm.harness.application.port.in.GetSessionHistoryQuery;
import dev.localllm.harness.application.port.in.ImportCollectionUseCase;
import dev.localllm.harness.application.port.in.IndexCollectionUseCase;
import dev.localllm.harness.application.port.in.InitProjectUseCase;
import dev.localllm.harness.application.port.in.ListCollectionsQuery;
import dev.localllm.harness.application.port.in.ListInstructionsQuery;
import dev.localllm.harness.application.port.in.ListMemoryQuery;
import dev.localllm.harness.application.port.in.ListModelsQuery;
import dev.localllm.harness.application.port.in.ListProvidersQuery;
import dev.localllm.harness.application.port.in.ListRunningModelsQuery;
import dev.localllm.harness.application.port.in.ListSessionsQuery;
import dev.localllm.harness.application.port.in.ListSkillsQuery;
import dev.localllm.harness.application.port.in.ListToolsQuery;
import dev.localllm.harness.application.port.in.LoadSkillQuery;
import dev.localllm.harness.application.port.in.LocateProjectRulesQuery;
import dev.localllm.harness.application.port.in.PurgeSessionsUseCase;
import dev.localllm.harness.application.port.in.ResumeSessionUseCase;
import dev.localllm.harness.application.port.in.RunAgentTurnUseCase;
import dev.localllm.harness.application.port.in.SaveAnswerUseCase;
import dev.localllm.harness.application.port.in.SaveModelMemoryUseCase;
import dev.localllm.harness.application.port.in.SearchKnowledgeQuery;
import dev.localllm.harness.application.port.in.SendMessageUseCase;
import dev.localllm.harness.application.port.in.StartSessionUseCase;
import dev.localllm.harness.application.port.in.StopModelUseCase;
import dev.localllm.harness.application.port.in.SwitchModelUseCase;
import dev.localllm.harness.application.port.in.SwitchProviderUseCase;
import dev.localllm.harness.application.port.in.ToggleKnowledgeUseCase;
import dev.localllm.harness.application.port.in.ToggleMemoryUseCase;
import dev.localllm.harness.application.port.in.ToggleThinkingUseCase;
import dev.localllm.harness.application.port.in.UpdateCollectionUseCase;
import dev.localllm.harness.application.port.in.UpdateMemoryUseCase;
import dev.localllm.harness.application.port.out.AgentEnginePort;
import dev.localllm.harness.application.port.out.AnswerFilePort;
import dev.localllm.harness.application.port.out.ApprovalPort;
import dev.localllm.harness.application.port.out.ChatModelPort;
import dev.localllm.harness.application.port.out.ContextBudgetPort;
import dev.localllm.harness.application.port.out.ConversationPort;
import dev.localllm.harness.application.port.out.DocumentSourcePort;
import dev.localllm.harness.application.port.out.EmbeddingPort;
import dev.localllm.harness.application.port.out.InstructionsPort;
import dev.localllm.harness.application.port.out.KnowledgeBundlePort;
import dev.localllm.harness.application.port.out.KnowledgeCatalogPort;
import dev.localllm.harness.application.port.out.KnowledgeSettingsPort;
import dev.localllm.harness.application.port.out.MemoryPort;
import dev.localllm.harness.application.port.out.MemoryRendererPort;
import dev.localllm.harness.application.port.out.ModelCatalogPort;
import dev.localllm.harness.application.port.out.PermissionSettingsPort;
import dev.localllm.harness.application.port.out.ProjectDirectoryPort;
import dev.localllm.harness.application.port.out.ProviderCatalogPort;
import dev.localllm.harness.application.port.out.RunningModelsPort;
import dev.localllm.harness.application.port.out.SessionCatalogPort;
import dev.localllm.harness.application.port.out.SessionSettingsPort;
import dev.localllm.harness.application.port.out.SessionTranscriptPort;
import dev.localllm.harness.application.port.out.SkillCatalogPort;
import dev.localllm.harness.application.port.out.ToolCallInspectorPort;
import dev.localllm.harness.application.port.out.ToolExecutorPort;
import dev.localllm.harness.application.port.out.TranscriptRendererPort;
import dev.localllm.harness.application.port.out.TurnOutputPort;
import dev.localllm.harness.application.port.out.VectorIndexPort;
import dev.localllm.harness.application.service.AddMemoryService;
import dev.localllm.harness.application.service.AddSessionToKnowledgeService;
import dev.localllm.harness.application.service.AgentEngineTurn;
import dev.localllm.harness.application.service.AgentLoopService;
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
import dev.localllm.harness.application.service.ForgetModelMemoryService;
import dev.localllm.harness.application.service.GetContextUsageQueryService;
import dev.localllm.harness.application.service.GetSessionHistoryQueryService;
import dev.localllm.harness.application.service.ImportCollectionService;
import dev.localllm.harness.application.service.IndexCollectionService;
import dev.localllm.harness.application.service.InitProjectService;
import dev.localllm.harness.application.service.KnowledgeCatalog;
import dev.localllm.harness.application.service.KnowledgeIndexer;
import dev.localllm.harness.application.service.ListCollectionsQueryService;
import dev.localllm.harness.application.service.ListInstructionsQueryService;
import dev.localllm.harness.application.service.ListMemoryQueryService;
import dev.localllm.harness.application.service.ListModelsQueryService;
import dev.localllm.harness.application.service.ListProvidersQueryService;
import dev.localllm.harness.application.service.ListRunningModelsQueryService;
import dev.localllm.harness.application.service.ListSessionsQueryService;
import dev.localllm.harness.application.service.ListSkillsQueryService;
import dev.localllm.harness.application.service.ListToolsQueryService;
import dev.localllm.harness.application.service.LoadSkillQueryService;
import dev.localllm.harness.application.service.LocateProjectRulesQueryService;
import dev.localllm.harness.application.service.MemoryCatalog;
import dev.localllm.harness.application.service.MemoryVectors;
import dev.localllm.harness.application.service.PurgeSessionsService;
import dev.localllm.harness.application.service.ResumeSessionService;
import dev.localllm.harness.application.service.SaveAnswerService;
import dev.localllm.harness.application.service.SaveModelMemoryService;
import dev.localllm.harness.application.service.SearchKnowledgeQueryService;
import dev.localllm.harness.application.service.SendMessageService;
import dev.localllm.harness.application.service.SessionRegistrar;
import dev.localllm.harness.application.service.SkillCatalog;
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
import dev.localllm.harness.infrastructure.config.HarnessProperties;

/**
 * Wires the framework-free application services to the infrastructure adapters.
 */
@Configuration(proxyBeanMethods = false)
public class BeanConfig {

  /**
   * Context window rules from {@code harness.context.*}.
   *
   * @param properties harness settings
   * @return context policy
   */
  @Bean
  public ContextPolicy contextPolicy(HarnessProperties properties) {
    HarnessProperties.Context context = properties.context();
    return new ContextPolicy(
        context.compactThreshold(), context.keepTailShare(), context.charsPerToken());
  }

  /**
   * Token estimates against the loaded context window.
   *
   * @param contextBudgetPort actual context window
   * @param policy context rules
   * @return the meter
   */
  @Bean
  public ContextMeter contextMeter(ContextBudgetPort contextBudgetPort, ContextPolicy policy) {
    return new ContextMeter(contextBudgetPort, policy);
  }

  /**
   * Limits of the system prompt sections.
   *
   * @param properties harness settings
   * @return the policy
   */
  @Bean
  public PromptPolicy promptPolicy(HarnessProperties properties) {
    return new PromptPolicy(properties.instructions().maxChars(),
        properties.memory().maxChars(), properties.skills().maxChars(),
        properties.knowledge().maxChars());
  }

  /**
   * System prompt of every turn: base prompt, the rules of the {@code INIT.md} files and the
   * long-term memory.
   *
   * @param instructionsPort reads the rules files
   * @param memoryCatalog selects the memory of the session
   * @param skillCatalog lists the skills of the session
   * @param knowledgeCatalog lists the knowledge collections of the session
   * @param searchKnowledgeQuery finds the fragments for a model without tools
   * @param policy limits of the sections
   * @return the builder
   */
  @Bean
  public SystemPromptBuilder systemPromptBuilder(InstructionsPort instructionsPort,
      MemoryCatalog memoryCatalog, SkillCatalog skillCatalog, KnowledgeCatalog knowledgeCatalog,
      SearchKnowledgeQuery searchKnowledgeQuery, PromptPolicy policy) {
    return new SystemPromptBuilder(instructionsPort, memoryCatalog, skillCatalog,
        knowledgeCatalog, searchKnowledgeQuery, policy);
  }

  /**
   * Skills of a session: global, and in a project also those of the project.
   *
   * @param skillCatalogPort skill folders
   * @param projectDirectoryPort tells the project of a working directory
   * @return the catalog
   */
  @Bean
  public SkillCatalog skillCatalog(SkillCatalogPort skillCatalogPort,
      ProjectDirectoryPort projectDirectoryPort) {
    return new SkillCatalog(skillCatalogPort, projectDirectoryPort);
  }

  /**
   * Lists the skills of a session.
   *
   * @param skillCatalog skills of a session
   * @param mapper converts the skills
   * @return the query
   */
  @Bean
  public ListSkillsQuery listSkillsQuery(SkillCatalog skillCatalog, TurnApplicationMapper mapper) {
    return new ListSkillsQueryService(skillCatalog, mapper);
  }

  /**
   * Loads a skill for the {@code skill} tool.
   *
   * @param skillCatalog skills of a session
   * @param mapper converts the skill
   * @return the query
   */
  @Bean
  public LoadSkillQuery loadSkillQuery(SkillCatalog skillCatalog, TurnApplicationMapper mapper) {
    return new LoadSkillQueryService(skillCatalog, mapper);
  }

  /**
   * Builds the message of {@code /<skill>}.
   *
   * @param skillCatalog skills of a session
   * @param mapper builds the result
   * @return the query
   */
  @Bean
  public ExpandSkillQuery expandSkillQuery(SkillCatalog skillCatalog,
      TurnApplicationMapper mapper) {
    return new ExpandSkillQueryService(skillCatalog, mapper);
  }

  /**
   * Query of the rules files that apply in a directory.
   *
   * @param systemPromptBuilder reads and limits the rules
   * @param mapper result mapper
   * @return the query
   */
  @Bean
  public ListInstructionsQuery listInstructionsQuery(
      SystemPromptBuilder systemPromptBuilder, TurnApplicationMapper mapper) {
    return new ListInstructionsQueryService(systemPromptBuilder, mapper);
  }

  /**
   * Finds the rules file of a project before {@code /init}.
   *
   * @param instructionsPort knows where rules files are
   * @return the query
   */
  @Bean
  public LocateProjectRulesQuery locateProjectRulesQuery(InstructionsPort instructionsPort) {
    return new LocateProjectRulesQueryService(instructionsPort);
  }

  /**
   * Writes the project rules: an agent turn, or a template for a model without tools.
   *
   * @param instructionsPort checks and writes the rules file
   * @param locateProjectRulesQuery finds the rules file of the project
   * @param runAgentTurnUseCase runs the turn that studies the project
   * @param mapper builds the agent command and the result
   * @return the use case
   */
  @Bean
  public InitProjectUseCase initProjectUseCase(InstructionsPort instructionsPort,
      LocateProjectRulesQuery locateProjectRulesQuery, RunAgentTurnUseCase runAgentTurnUseCase,
      TurnApplicationMapper mapper) {
    return new InitProjectService(instructionsPort, locateProjectRulesQuery, runAgentTurnUseCase,
        mapper);
  }

  /**
   * History compaction shared by the automatic and the manual path.
   *
   * @param conversationPort conversation history storage
   * @param chatModelPort language model writing the summary
   * @param contextMeter token estimates and the budget of the kept tail
   * @return the compactor
   */
  @Bean
  public ConversationCompactor conversationCompactor(
      ConversationPort conversationPort,
      ChatModelPort chatModelPort,
      ContextMeter contextMeter) {
    return new ConversationCompactor(conversationPort, chatModelPort, contextMeter);
  }

  /**
   * Stores the session metadata on the first answered turn.
   *
   * @param sessionCatalogPort session metadata storage
   * @param sessionSettingsPort storage of the memory switch
   * @param knowledgeSettingsPort storage of the knowledge base switch
   * @param clock source of session timestamps
   * @return the registrar
   */
  @Bean
  public SessionRegistrar sessionRegistrar(SessionCatalogPort sessionCatalogPort,
      SessionSettingsPort sessionSettingsPort, KnowledgeSettingsPort knowledgeSettingsPort,
      Clock clock) {
    return new SessionRegistrar(
        sessionCatalogPort, sessionSettingsPort, knowledgeSettingsPort, clock);
  }

  /**
   * Cancellation request shared by the cancel use case and the agent loop.
   *
   * @return the cancellation state
   */
  @Bean
  public TurnCancellation turnCancellation() {
    return new TurnCancellation();
  }

  /**
   * Agent loop limits from {@code harness.agent.*}.
   *
   * @param properties harness settings
   * @return agent policy
   */
  @Bean
  public AgentPolicy agentPolicy(HarnessProperties properties) {
    HarnessProperties.Agent agent = properties.agent();
    return new AgentPolicy(agent.maxIterations(), agent.maxParseFailures());
  }

  /**
   * Chooses the tools of a turn.
   *
   * @param toolExecutorPort tool registry
   * @param skillCatalog tells whether a session sees skills
   * @param knowledgeCatalog tells whether a session sees knowledge collections
   * @param turnOutputPort tells whether the client opens new chats
   * @return the selection
   */
  @Bean
  public TurnTools turnTools(ToolExecutorPort toolExecutorPort, SkillCatalog skillCatalog,
      KnowledgeCatalog knowledgeCatalog, TurnOutputPort turnOutputPort) {
    return new TurnTools(toolExecutorPort, skillCatalog, knowledgeCatalog, turnOutputPort);
  }

  /**
   * Checks the tool calls of both turn paths against the permission mode.
   *
   * @param toolExecutorPort tool registry
   * @param inspectorPort tells what a call touches
   * @param settingsPort permission rules of the project
   * @param approvalPort asks the user
   * @param cancellation cancellation request of the turn
   * @return the guard
   */
  @Bean
  public ToolCallGuard toolCallGuard(ToolExecutorPort toolExecutorPort,
      ToolCallInspectorPort inspectorPort, PermissionSettingsPort settingsPort,
      ApprovalPort approvalPort, TurnCancellation cancellation) {
    return new ToolCallGuard(
        toolExecutorPort, inspectorPort, settingsPort, approvalPort, cancellation);
  }

  /**
   * Consents to every call, as the agent worked before the permission modes.
   *
   * @return the consent
   */
  @Bean
  public ApprovalPort approvalPort() {
    // shortcut: nobody is asked yet, replace with the terminal question in stage P3 of
    // docs/permission-modes-plan.md.
    return request -> CompletableFuture.completedFuture(ApprovalDecision.allow());
  }

  /**
   * Permission settings of a project without rules.
   *
   * @return the settings
   */
  @Bean
  public PermissionSettingsPort permissionSettingsPort() {
    // shortcut: .harness/settings.json is not read yet, replace with its adapter in stage P3.
    return new PermissionSettingsPort() {
      @Override
      public PermissionRules load(Path workingDirectory) {
        return PermissionRules.NONE;
      }

      @Override
      public void allow(Path workingDirectory, PermissionRule rule) {
        // Nothing is stored: the consent above never adds a rule.
      }
    };
  }

  /**
   * Loop of a turn with tool calls, shared by agent turns and chat turns with memory tools.
   *
   * @param conversationPort conversation history storage
   * @param sessionRegistrar stores the session metadata on the first turn
   * @param chatModelPort language model
   * @param toolCallGuard runs the tool calls the user allows
   * @param turnOutputPort terminal presentation
   * @param compactor automatic compaction
   * @param systemPromptBuilder system message of every request
   * @param cancellation cancellation state checked between steps
   * @param policy loop limits
   * @param mapper result mapper
   * @return the loop
   */
  @Bean
  public ToolLoop toolLoop(
      ConversationPort conversationPort,
      SessionRegistrar sessionRegistrar,
      ChatModelPort chatModelPort,
      ToolCallGuard toolCallGuard,
      TurnOutputPort turnOutputPort,
      ConversationCompactor compactor,
      SystemPromptBuilder systemPromptBuilder,
      TurnCancellation cancellation,
      AgentPolicy policy,
      TurnApplicationMapper mapper) {
    return new ToolLoop(conversationPort, sessionRegistrar, chatModelPort, toolCallGuard,
        turnOutputPort, compactor, systemPromptBuilder, cancellation, policy, mapper);
  }

  /**
   * Chat turn use case.
   *
   * @param conversationPort conversation history storage
   * @param sessionRegistrar stores the session metadata on the first turn
   * @param chatModelPort language model
   * @param turnOutputPort terminal presentation
   * @param compactor automatic compaction
   * @param systemPromptBuilder rules in front of the history
   * @param toolLoop runs chat turns with the memory tools
   * @param engineTurn runs chat turns of a provider that drives the agent loop itself
   * @param turnTools selects the memory tools
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public SendMessageUseCase sendMessageUseCase(
      ConversationPort conversationPort,
      SessionRegistrar sessionRegistrar,
      ChatModelPort chatModelPort,
      TurnOutputPort turnOutputPort,
      ConversationCompactor compactor,
      SystemPromptBuilder systemPromptBuilder,
      ToolLoop toolLoop,
      AgentEngineTurn engineTurn,
      TurnTools turnTools,
      TurnApplicationMapper mapper) {
    return new SendMessageService(conversationPort, sessionRegistrar, chatModelPort,
        turnOutputPort, compactor, systemPromptBuilder, toolLoop, engineTurn, turnTools, mapper);
  }

  /**
   * Turns of the providers that drive the agent loop themselves, such as Claude Code.
   *
   * @param providerCatalogPort tells which providers drive the loop
   * @param agentEnginePort engines of those providers
   * @param conversationPort conversation history storage
   * @param sessionRegistrar stores the session metadata on the first turn
   * @param toolCallGuard runs the tool calls the user allows
   * @param turnOutputPort terminal presentation
   * @param systemPromptBuilder system prompt handed to the engine
   * @param cancellation cancellation state checked by the tool gateway
   * @param mapper result mapper
   * @return the engine path
   */
  @Bean
  public AgentEngineTurn agentEngineTurn(
      ProviderCatalogPort providerCatalogPort,
      AgentEnginePort agentEnginePort,
      ConversationPort conversationPort,
      SessionRegistrar sessionRegistrar,
      ToolCallGuard toolCallGuard,
      TurnOutputPort turnOutputPort,
      SystemPromptBuilder systemPromptBuilder,
      TurnCancellation cancellation,
      TurnApplicationMapper mapper) {
    return new AgentEngineTurn(providerCatalogPort, agentEnginePort, conversationPort,
        sessionRegistrar, toolCallGuard, turnOutputPort, systemPromptBuilder, cancellation,
        mapper);
  }

  /**
   * Agent turn use case.
   *
   * @param toolLoop runs the turn
   * @param engineTurn runs the turn of a provider that drives the agent loop itself
   * @param turnTools selects the tools
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public RunAgentTurnUseCase runAgentTurnUseCase(ToolLoop toolLoop, AgentEngineTurn engineTurn,
      TurnTools turnTools, TurnApplicationMapper mapper) {
    return new AgentLoopService(toolLoop, engineTurn, turnTools, mapper);
  }

  /**
   * The model saves a memory entry; the user sees the change.
   *
   * @param addMemoryUseCase saves the entry
   * @param turnOutputPort presentation of the turn
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public SaveModelMemoryUseCase saveModelMemoryUseCase(AddMemoryUseCase addMemoryUseCase,
      TurnOutputPort turnOutputPort, TurnApplicationMapper mapper) {
    return new SaveModelMemoryService(addMemoryUseCase, turnOutputPort, mapper);
  }

  /**
   * The model removes a memory entry; the user sees the change.
   *
   * @param deleteMemoryUseCase removes the entry
   * @param turnOutputPort presentation of the turn
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public ForgetModelMemoryUseCase forgetModelMemoryUseCase(
      DeleteMemoryUseCase deleteMemoryUseCase, TurnOutputPort turnOutputPort,
      TurnApplicationMapper mapper) {
    return new ForgetModelMemoryService(deleteMemoryUseCase, turnOutputPort, mapper);
  }

  /**
   * Turn cancellation use case.
   *
   * @param chatModelPort language model
   * @param cancellation cancellation state checked by the agent loop
   * @param agentEnginePort agent engines of the providers that drive the loop themselves
   * @return the use case
   */
  @Bean
  public CancelTurnUseCase cancelTurnUseCase(ChatModelPort chatModelPort,
      TurnCancellation cancellation, AgentEnginePort agentEnginePort) {
    return new CancelTurnService(chatModelPort, cancellation, agentEnginePort);
  }

  /**
   * Model switch use case.
   *
   * @param modelCatalogPort installed models
   * @param providerCatalogPort kind of the provider for errors
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public SwitchModelUseCase switchModelUseCase(
      ModelCatalogPort modelCatalogPort, ProviderCatalogPort providerCatalogPort,
      TurnApplicationMapper mapper) {
    return new SwitchModelService(modelCatalogPort, providerCatalogPort, mapper);
  }

  /**
   * Model stop use case.
   *
   * @param runningModelsPort models loaded by the model server
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public StopModelUseCase stopModelUseCase(
      RunningModelsPort runningModelsPort, TurnApplicationMapper mapper) {
    return new StopModelService(runningModelsPort, mapper);
  }

  /**
   * Provider switch use case.
   *
   * @param providerCatalogPort providers and their availability
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public SwitchProviderUseCase switchProviderUseCase(
      ProviderCatalogPort providerCatalogPort, TurnApplicationMapper mapper) {
    return new SwitchProviderService(providerCatalogPort, mapper);
  }

  /**
   * Providers query.
   *
   * @param providerCatalogPort providers and their availability
   * @param mapper result mapper
   * @return the query
   */
  @Bean
  public ListProvidersQuery listProvidersQuery(
      ProviderCatalogPort providerCatalogPort, TurnApplicationMapper mapper) {
    return new ListProvidersQueryService(providerCatalogPort, mapper);
  }

  /**
   * Thinking toggle use case.
   *
   * @param modelCatalogPort installed models
   * @param providerCatalogPort kind of the provider for errors
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public ToggleThinkingUseCase toggleThinkingUseCase(
      ModelCatalogPort modelCatalogPort, ProviderCatalogPort providerCatalogPort,
      TurnApplicationMapper mapper) {
    return new ToggleThinkingService(modelCatalogPort, providerCatalogPort, mapper);
  }

  /**
   * Memory switch of a session.
   *
   * @param sessionCatalogPort tells whether the session is stored
   * @param sessionSettingsPort stores the switch
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public ToggleMemoryUseCase toggleMemoryUseCase(SessionCatalogPort sessionCatalogPort,
      SessionSettingsPort sessionSettingsPort, TurnApplicationMapper mapper) {
    return new ToggleMemoryService(sessionCatalogPort, sessionSettingsPort, mapper);
  }

  /**
   * Session start use case.
   *
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public StartSessionUseCase startSessionUseCase(TurnApplicationMapper mapper) {
    return new StartSessionService(mapper);
  }

  /**
   * Session resume use case.
   *
   * @param sessionCatalogPort session metadata storage
   * @param providerCatalogPort providers and their availability
   * @param sessionSettingsPort stored memory switch of the session
   * @param knowledgeSettingsPort stored knowledge base switch of the session
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public ResumeSessionUseCase resumeSessionUseCase(SessionCatalogPort sessionCatalogPort,
      ProviderCatalogPort providerCatalogPort, SessionSettingsPort sessionSettingsPort,
      KnowledgeSettingsPort knowledgeSettingsPort, TurnApplicationMapper mapper) {
    return new ResumeSessionService(sessionCatalogPort, providerCatalogPort,
        sessionSettingsPort, knowledgeSettingsPort, mapper);
  }

  /**
   * Stored sessions query.
   *
   * @param sessionCatalogPort session metadata storage
   * @param mapper result mapper
   * @return the query
   */
  @Bean
  public ListSessionsQuery listSessionsQuery(
      SessionCatalogPort sessionCatalogPort, TurnApplicationMapper mapper) {
    return new ListSessionsQueryService(sessionCatalogPort, mapper);
  }

  /**
   * Stored session history query.
   *
   * @param sessionCatalogPort session metadata storage
   * @param conversationPort conversation storage
   * @param mapper result mapper
   * @return the query
   */
  @Bean
  public GetSessionHistoryQuery getSessionHistoryQuery(SessionCatalogPort sessionCatalogPort,
      ConversationPort conversationPort, TurnApplicationMapper mapper) {
    return new GetSessionHistoryQueryService(sessionCatalogPort, conversationPort, mapper);
  }

  /**
   * Stored sessions purge use case.
   *
   * @param sessionCatalogPort session metadata storage
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public PurgeSessionsUseCase purgeSessionsUseCase(
      SessionCatalogPort sessionCatalogPort, TurnApplicationMapper mapper) {
    return new PurgeSessionsService(sessionCatalogPort, mapper);
  }

  /**
   * Single stored session deletion use case.
   *
   * @param sessionCatalogPort session metadata storage
   * @return the use case
   */
  @Bean
  public DeleteSessionUseCase deleteSessionUseCase(SessionCatalogPort sessionCatalogPort) {
    return new DeleteSessionService(sessionCatalogPort);
  }

  /**
   * Manual compaction use case.
   *
   * @param compactor history compaction
   * @param engineTurn compaction of a provider that drives the agent loop
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public CompactSessionUseCase compactSessionUseCase(ConversationCompactor compactor,
      AgentEngineTurn engineTurn, TurnApplicationMapper mapper) {
    return new CompactSessionService(compactor, engineTurn, mapper);
  }

  /**
   * Answer saving use case.
   *
   * @param conversationPort conversation history storage
   * @param answerFilePort writes the file
   * @param clock source of generated file names
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public SaveAnswerUseCase saveAnswerUseCase(ConversationPort conversationPort,
      AnswerFilePort answerFilePort, Clock clock, TurnApplicationMapper mapper) {
    return new SaveAnswerService(conversationPort, answerFilePort, clock, mapper);
  }

  /**
   * Rules of the long-term memory shared by its use cases.
   *
   * @param memoryPort storage of the entries
   * @param projectDirectoryPort tells a project from a chat
   * @param vectorIndexPort stores the vectors of the entries
   * @param embeddingPort embeds the entries and the questions
   * @return the catalog
   */
  @Bean
  public MemoryCatalog memoryCatalog(MemoryPort memoryPort,
      ProjectDirectoryPort projectDirectoryPort, VectorIndexPort vectorIndexPort,
      EmbeddingPort embeddingPort) {
    return new MemoryCatalog(memoryPort, projectDirectoryPort,
        new MemoryVectors(memoryPort, vectorIndexPort, embeddingPort));
  }

  /**
   * Saves a fact to the long-term memory.
   *
   * @param memoryCatalog checks the text, finds the project and stores the entry
   * @param clock time of saving
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public AddMemoryUseCase addMemoryUseCase(MemoryCatalog memoryCatalog, Clock clock,
      TurnApplicationMapper mapper) {
    return new AddMemoryService(memoryCatalog, clock, mapper);
  }

  /**
   * Changes the text of a memory entry.
   *
   * @param memoryCatalog finds the entry, checks the text and stores the change
   * @param clock time of the change
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public UpdateMemoryUseCase updateMemoryUseCase(MemoryCatalog memoryCatalog,
      Clock clock, TurnApplicationMapper mapper) {
    return new UpdateMemoryService(memoryCatalog, clock, mapper);
  }

  /**
   * Removes a memory entry.
   *
   * @param memoryCatalog finds the entry
   * @param memoryPort removes it
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public DeleteMemoryUseCase deleteMemoryUseCase(MemoryCatalog memoryCatalog,
      MemoryPort memoryPort, TurnApplicationMapper mapper) {
    return new DeleteMemoryService(memoryCatalog, memoryPort, mapper);
  }

  /**
   * Lists the memory of a session, or the whole memory.
   *
   * @param memoryCatalog selects the entries
   * @param mapper result mapper
   * @return the query
   */
  @Bean
  public ListMemoryQuery listMemoryQuery(MemoryCatalog memoryCatalog,
      TurnApplicationMapper mapper) {
    return new ListMemoryQueryService(memoryCatalog, mapper);
  }

  /**
   * Exports the memory to Markdown.
   *
   * @param memoryCatalog selects the entries
   * @param memoryRendererPort renders the document
   * @param answerFilePort writes the file
   * @param clock source of the export time and generated file names
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public ExportMemoryUseCase exportMemoryUseCase(MemoryCatalog memoryCatalog,
      MemoryRendererPort memoryRendererPort, AnswerFilePort answerFilePort, Clock clock,
      TurnApplicationMapper mapper) {
    return new ExportMemoryService(memoryCatalog, memoryRendererPort, answerFilePort, clock,
        mapper);
  }

  /**
   * Session export use case.
   *
   * @param sessionCatalogPort session metadata storage
   * @param sessionTranscriptPort everything stored about a session
   * @param transcriptRendererPort renders the Markdown document
   * @param answerFilePort writes the file
   * @param memoryCatalog selects the memory of the session
   * @param clock source of the export time and generated file names
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public ExportSessionUseCase exportSessionUseCase(SessionCatalogPort sessionCatalogPort,
      SessionTranscriptPort sessionTranscriptPort, TranscriptRendererPort transcriptRendererPort,
      AnswerFilePort answerFilePort, MemoryCatalog memoryCatalog, Clock clock,
      TurnApplicationMapper mapper) {
    return new ExportSessionService(sessionCatalogPort, sessionTranscriptPort,
        transcriptRendererPort, answerFilePort, memoryCatalog, clock, mapper);
  }

  /**
   * Context usage query.
   *
   * @param conversationPort conversation history storage
   * @param contextMeter token estimates
   * @param systemPromptBuilder system prompt of the next turn
   * @param engineTurn context reported by the agent engine of a provider
   * @param mapper result mapper
   * @return the query
   */
  @Bean
  public GetContextUsageQuery getContextUsageQuery(ConversationPort conversationPort,
      ContextMeter contextMeter, SystemPromptBuilder systemPromptBuilder,
      AgentEngineTurn engineTurn, TurnApplicationMapper mapper) {
    return new GetContextUsageQueryService(
        conversationPort, contextMeter, systemPromptBuilder, engineTurn, mapper);
  }

  /**
   * Installed models query.
   *
   * @param modelCatalogPort installed models
   * @param runningModelsPort models loaded by the model server
   * @param mapper result mapper
   * @return the query
   */
  @Bean
  public ListModelsQuery listModelsQuery(ModelCatalogPort modelCatalogPort,
      RunningModelsPort runningModelsPort, TurnApplicationMapper mapper) {
    return new ListModelsQueryService(modelCatalogPort, runningModelsPort, mapper);
  }

  /**
   * Loaded models query.
   *
   * @param runningModelsPort models loaded by the model server
   * @param mapper result mapper
   * @return the query
   */
  @Bean
  public ListRunningModelsQuery listRunningModelsQuery(
      RunningModelsPort runningModelsPort, TurnApplicationMapper mapper) {
    return new ListRunningModelsQueryService(runningModelsPort, mapper);
  }

  /**
   * Available tools query.
   *
   * @param toolExecutorPort tool registry
   * @param turnOutputPort tells whether the client opens new chats
   * @param mapper result mapper
   * @return the query
   */
  @Bean
  public ListToolsQuery listToolsQuery(
      ToolExecutorPort toolExecutorPort, TurnOutputPort turnOutputPort,
      TurnApplicationMapper mapper) {
    return new ListToolsQueryService(toolExecutorPort, turnOutputPort, mapper);
  }

  /**
   * Rules of the knowledge base shared by its use cases.
   *
   * @param catalogPort storage of the collection manifests
   * @param projectDirectoryPort tells a project from a chat
   * @return the catalog
   */
  @Bean
  public KnowledgeCatalog knowledgeCatalog(KnowledgeCatalogPort catalogPort,
      ProjectDirectoryPort projectDirectoryPort) {
    return new KnowledgeCatalog(catalogPort, projectDirectoryPort);
  }

  /**
   * Cuts documents into chunks.
   *
   * @return the chunker
   */
  @Bean
  public TextChunker textChunker() {
    return new TextChunker();
  }

  /**
   * Indexes the collections, one indexing per collection.
   *
   * @param catalogPort stores a collection whose embedding model changed
   * @param vectorIndexPort the index
   * @param documentSourcePort lists and reads the documents
   * @param embeddingPort the active embedding model
   * @param chunker cuts documents into chunks
   * @param cancellation tells whether a turn runs
   * @param turnOutputPort receives the progress
   * @param mapper builds the progress and the result
   * @return the indexer
   */
  @Bean
  public KnowledgeIndexer knowledgeIndexer(KnowledgeCatalogPort catalogPort,
      VectorIndexPort vectorIndexPort, DocumentSourcePort documentSourcePort,
      EmbeddingPort embeddingPort, TextChunker chunker, TurnCancellation cancellation,
      TurnOutputPort turnOutputPort, KnowledgeApplicationMapper mapper) {
    return new KnowledgeIndexer(catalogPort, vectorIndexPort, documentSourcePort, embeddingPort,
        chunker, cancellation, turnOutputPort, mapper);
  }

  /**
   * Creates a knowledge collection.
   *
   * @param knowledgeCatalog checks the name and finds the project
   * @param catalogPort stores the collection
   * @param documentSourcePort tells a folder from a file
   * @param embeddingPort the active embedding model
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public CreateCollectionUseCase createCollectionUseCase(KnowledgeCatalog knowledgeCatalog,
      KnowledgeCatalogPort catalogPort, DocumentSourcePort documentSourcePort,
      EmbeddingPort embeddingPort, KnowledgeApplicationMapper mapper) {
    return new CreateCollectionService(knowledgeCatalog, catalogPort, documentSourcePort,
        embeddingPort, mapper);
  }

  /**
   * Changes the sources or the switch of a collection.
   *
   * @param knowledgeCatalog finds the collection
   * @param catalogPort stores the change
   * @param documentSourcePort tells a folder from a file
   * @param vectorIndexPort counts the indexed documents
   * @param indexer drops the documents of removed sources
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public UpdateCollectionUseCase updateCollectionUseCase(KnowledgeCatalog knowledgeCatalog,
      KnowledgeCatalogPort catalogPort, DocumentSourcePort documentSourcePort,
      VectorIndexPort vectorIndexPort, KnowledgeIndexer indexer,
      KnowledgeApplicationMapper mapper) {
    return new UpdateCollectionService(knowledgeCatalog, catalogPort, documentSourcePort,
        vectorIndexPort, indexer, mapper);
  }

  /**
   * Deletes a collection with its index.
   *
   * @param knowledgeCatalog finds the collection
   * @param catalogPort removes the manifest
   * @param vectorIndexPort removes the index
   * @param indexer refuses a collection being indexed
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public DeleteCollectionUseCase deleteCollectionUseCase(KnowledgeCatalog knowledgeCatalog,
      KnowledgeCatalogPort catalogPort, VectorIndexPort vectorIndexPort,
      KnowledgeIndexer indexer, KnowledgeApplicationMapper mapper) {
    return new DeleteCollectionService(knowledgeCatalog, catalogPort, vectorIndexPort, indexer,
        mapper);
  }

  /**
   * Indexes a collection.
   *
   * @param knowledgeCatalog finds the collection
   * @param indexer indexes it
   * @return the use case
   */
  @Bean
  public IndexCollectionUseCase indexCollectionUseCase(KnowledgeCatalog knowledgeCatalog,
      KnowledgeIndexer indexer) {
    return new IndexCollectionService(knowledgeCatalog, indexer);
  }

  /**
   * Stops the indexing of a collection.
   *
   * @param knowledgeCatalog finds the collection
   * @param indexer runs the indexing
   * @return the use case
   */
  @Bean
  public CancelIndexingUseCase cancelIndexingUseCase(KnowledgeCatalog knowledgeCatalog,
      KnowledgeIndexer indexer) {
    return new CancelIndexingService(knowledgeCatalog, indexer);
  }

  /**
   * Lists the knowledge collections.
   *
   * @param knowledgeCatalog tells the visible collections
   * @param vectorIndexPort counts the indexed documents
   * @param indexer tells the collections being indexed
   * @param mapper result mapper
   * @return the query
   */
  @Bean
  public ListCollectionsQuery listCollectionsQuery(KnowledgeCatalog knowledgeCatalog,
      VectorIndexPort vectorIndexPort, KnowledgeIndexer indexer,
      KnowledgeApplicationMapper mapper) {
    return new ListCollectionsQueryService(knowledgeCatalog, vectorIndexPort, indexer, mapper);
  }

  /**
   * Searches the knowledge base by meaning.
   *
   * @param knowledgeCatalog tells the collections a session searches
   * @param vectorIndexPort finds the closest chunks
   * @param embeddingPort embeds the query
   * @param mapper result mapper
   * @return the query
   */
  @Bean
  public SearchKnowledgeQuery searchKnowledgeQuery(KnowledgeCatalog knowledgeCatalog,
      VectorIndexPort vectorIndexPort, EmbeddingPort embeddingPort,
      KnowledgeApplicationMapper mapper) {
    return new SearchKnowledgeQueryService(
        knowledgeCatalog, vectorIndexPort, embeddingPort, mapper);
  }

  /**
   * Knowledge base switch of a session.
   *
   * @param sessionCatalogPort tells whether the session is stored
   * @param knowledgeSettingsPort stores the switch
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public ToggleKnowledgeUseCase toggleKnowledgeUseCase(SessionCatalogPort sessionCatalogPort,
      KnowledgeSettingsPort knowledgeSettingsPort, KnowledgeApplicationMapper mapper) {
    return new ToggleKnowledgeService(sessionCatalogPort, knowledgeSettingsPort, mapper);
  }

  /**
   * Adds a session to the collection of saved conversations.
   *
   * @param catalogPort finds or stores the collection
   * @param transcriptPort tells whether the session has messages
   * @param embeddingPort the active embedding model
   * @param indexer indexes the collection
   * @return the use case
   */
  @Bean
  public AddSessionToKnowledgeUseCase addSessionToKnowledgeUseCase(
      KnowledgeCatalogPort catalogPort, SessionTranscriptPort transcriptPort,
      EmbeddingPort embeddingPort, KnowledgeIndexer indexer) {
    return new AddSessionToKnowledgeService(catalogPort, transcriptPort, embeddingPort, indexer);
  }

  /**
   * Exports a collection for another system.
   *
   * @param knowledgeCatalog finds the collection
   * @param vectorIndexPort reads its chunks
   * @param indexer refuses a collection being indexed
   * @param bundlePort writes the file
   * @param answerFilePort tells directories from files
   * @param clock time of the export
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public ExportCollectionUseCase exportCollectionUseCase(KnowledgeCatalog knowledgeCatalog,
      VectorIndexPort vectorIndexPort, KnowledgeIndexer indexer, KnowledgeBundlePort bundlePort,
      AnswerFilePort answerFilePort, Clock clock, KnowledgeApplicationMapper mapper) {
    return new ExportCollectionService(knowledgeCatalog, vectorIndexPort, indexer, bundlePort,
        answerFilePort, clock, mapper);
  }

  /**
   * Creates a collection from an exported bundle.
   *
   * @param knowledgeCatalog finds the project and a free name
   * @param catalogPort stores the collection
   * @param vectorIndexPort drops an index that could not be completed
   * @param embeddingPort the active embedding model
   * @param bundlePort reads the file
   * @param indexer embeds and stores the chunks
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public ImportCollectionUseCase importCollectionUseCase(KnowledgeCatalog knowledgeCatalog,
      KnowledgeCatalogPort catalogPort, VectorIndexPort vectorIndexPort,
      EmbeddingPort embeddingPort, KnowledgeBundlePort bundlePort, KnowledgeIndexer indexer,
      KnowledgeApplicationMapper mapper) {
    return new ImportCollectionService(knowledgeCatalog, catalogPort, vectorIndexPort,
        embeddingPort, bundlePort, indexer, mapper);
  }
}
