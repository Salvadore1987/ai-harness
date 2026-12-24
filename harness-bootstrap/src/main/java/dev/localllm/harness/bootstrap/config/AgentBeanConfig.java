package dev.localllm.harness.bootstrap.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.port.in.CreateAgentUseCase;
import dev.localllm.harness.application.port.in.DeleteAgentUseCase;
import dev.localllm.harness.application.port.in.DescribeAgentsQuery;
import dev.localllm.harness.application.port.in.ExportAgentUseCase;
import dev.localllm.harness.application.port.in.GetAgentQuery;
import dev.localllm.harness.application.port.in.GetSubAgentHistoryQuery;
import dev.localllm.harness.application.port.in.ListAgentsQuery;
import dev.localllm.harness.application.port.in.PreviewAgentImportQuery;
import dev.localllm.harness.application.port.in.SaveAgentUseCase;
import dev.localllm.harness.application.port.in.SetAgentParallelUseCase;
import dev.localllm.harness.application.port.in.ToggleAgentAutostartUseCase;
import dev.localllm.harness.application.port.in.ValidateAgentQuery;
import dev.localllm.harness.application.port.out.AgentCatalogPort;
import dev.localllm.harness.application.port.out.AgentDraftPort;
import dev.localllm.harness.application.port.out.AgentEnginePort;
import dev.localllm.harness.application.port.out.AgentFilePort;
import dev.localllm.harness.application.port.out.AgentsRendererPort;
import dev.localllm.harness.application.port.out.AnswerFilePort;
import dev.localllm.harness.application.port.out.ApprovalPort;
import dev.localllm.harness.application.port.out.ChatModelPort;
import dev.localllm.harness.application.port.out.ModelCatalogPort;
import dev.localllm.harness.application.port.out.PermissionSettingsPort;
import dev.localllm.harness.application.port.out.ProjectDirectoryPort;
import dev.localllm.harness.application.port.out.ProviderCatalogPort;
import dev.localllm.harness.application.port.out.SessionCatalogPort;
import dev.localllm.harness.application.port.out.SessionSettingsPort;
import dev.localllm.harness.application.port.out.SubAgentRecordPort;
import dev.localllm.harness.application.port.out.ToolCallInspectorPort;
import dev.localllm.harness.application.port.out.ToolExecutorPort;
import dev.localllm.harness.application.port.out.TurnOutputPort;
import dev.localllm.harness.application.port.out.WorkflowCatalogPort;
import dev.localllm.harness.application.service.AgentCatalog;
import dev.localllm.harness.application.service.AgentParallelLimit;
import dev.localllm.harness.application.service.AgentTurns;
import dev.localllm.harness.application.service.AgentValidator;
import dev.localllm.harness.application.service.ContextMeter;
import dev.localllm.harness.application.service.CreateAgentService;
import dev.localllm.harness.application.service.DeleteAgentService;
import dev.localllm.harness.application.service.DescribeAgentsQueryService;
import dev.localllm.harness.application.service.ExportAgentService;
import dev.localllm.harness.application.service.GetAgentQueryService;
import dev.localllm.harness.application.service.GetSubAgentHistoryQueryService;
import dev.localllm.harness.application.service.ListAgentsQueryService;
import dev.localllm.harness.application.service.PreviewAgentImportQueryService;
import dev.localllm.harness.application.service.RunSubAgentService;
import dev.localllm.harness.application.service.SaveAgentService;
import dev.localllm.harness.application.service.SkillCatalog;
import dev.localllm.harness.application.service.SubAgentTool;
import dev.localllm.harness.application.service.SystemPromptBuilder;
import dev.localllm.harness.application.service.SetAgentParallelService;
import dev.localllm.harness.application.service.ToggleAgentAutostartService;
import dev.localllm.harness.application.service.TurnCancellation;
import dev.localllm.harness.application.service.ValidateAgentQueryService;
import dev.localllm.harness.application.service.WorkflowCatalog;
import dev.localllm.harness.infrastructure.config.HarnessProperties;

/**
 * Wires the agent use cases: the application core has no Spring annotations.
 */
@Configuration(proxyBeanMethods = false)
public class AgentBeanConfig {

  /**
   * Tells which agents a session sees.
   *
   * @param catalogPort agent files
   * @param projectDirectoryPort tells a project from a chat
   * @return the bean
   */
  @Bean
  public AgentCatalog agentCatalog(AgentCatalogPort catalogPort,
      ProjectDirectoryPort projectDirectoryPort) {
    return new AgentCatalog(catalogPort, projectDirectoryPort);
  }

  /**
   * Checks the rules of an agent.
   *
   * @param providerCatalogPort configured providers
   * @param skillCatalog skills a session sees
   * @return the bean
   */
  @Bean
  public AgentValidator agentValidator(ProviderCatalogPort providerCatalogPort,
      SkillCatalog skillCatalog) {
    return new AgentValidator(providerCatalogPort, skillCatalog);
  }

  /**
   * Lists the agents.
   *
   * @param agentCatalog agents of the session
   * @param validator finds the mistakes
   * @param mapper result mapper
   * @return the bean
   */
  @Bean
  public ListAgentsQuery listAgentsQuery(AgentCatalog agentCatalog, AgentValidator validator,
      AgentApplicationMapper mapper) {
    return new ListAgentsQueryService(agentCatalog, validator, mapper);
  }

  /**
   * Reads an agent.
   *
   * @param agentCatalog tells where the files live
   * @param catalogPort agent files
   * @param validator finds the mistakes
   * @param workflowCatalog tells the project of the workflows
   * @param workflowCatalogPort workflow files, tell which ones use the agent
   * @param mapper result mapper
   * @return the bean
   */
  @Bean
  public GetAgentQuery getAgentQuery(AgentCatalog agentCatalog, AgentCatalogPort catalogPort,
      AgentValidator validator, WorkflowCatalog workflowCatalog,
      WorkflowCatalogPort workflowCatalogPort, AgentApplicationMapper mapper) {
    return new GetAgentQueryService(agentCatalog, catalogPort, validator, workflowCatalog,
        workflowCatalogPort, mapper);
  }

  /**
   * Checks an agent.
   *
   * @param validator finds the mistakes
   * @return the bean
   */
  @Bean
  public ValidateAgentQuery validateAgentQuery(AgentValidator validator) {
    return new ValidateAgentQueryService(validator);
  }

  /**
   * Writes an agent.
   *
   * @param agentCatalog tells where the files live
   * @param catalogPort agent files
   * @param validator finds the mistakes
   * @param mapper result mapper
   * @return the bean
   */
  @Bean
  public SaveAgentUseCase saveAgentUseCase(AgentCatalog agentCatalog,
      AgentCatalogPort catalogPort, AgentValidator validator, AgentApplicationMapper mapper) {
    return new SaveAgentService(agentCatalog, catalogPort, validator, mapper);
  }

  /**
   * Creates an agent the model describes.
   *
   * @param draftPort reads the agent from the call
   * @param agentCatalog tells where the files live
   * @param catalogPort agent files
   * @param validator finds the mistakes
   * @param providerCatalogPort configured providers
   * @return the bean
   */
  @Bean
  public CreateAgentUseCase createAgentUseCase(AgentDraftPort draftPort,
      AgentCatalog agentCatalog, AgentCatalogPort catalogPort, AgentValidator validator,
      ProviderCatalogPort providerCatalogPort) {
    return new CreateAgentService(
        draftPort, agentCatalog, catalogPort, validator, providerCatalogPort);
  }

  /**
   * Exports an agent.
   *
   * @param agentCatalog tells where the files live
   * @param catalogPort agent files
   * @param agentFilePort reads the text of a file
   * @param providerCatalogPort configured providers
   * @param answerFilePort writes the file
   * @param mapper result mapper
   * @return the bean
   */
  @Bean
  public ExportAgentUseCase exportAgentUseCase(AgentCatalog agentCatalog,
      AgentCatalogPort catalogPort, AgentFilePort agentFilePort,
      ProviderCatalogPort providerCatalogPort, AnswerFilePort answerFilePort,
      AgentApplicationMapper mapper) {
    return new ExportAgentService(agentCatalog, catalogPort, agentFilePort, providerCatalogPort,
        answerFilePort, mapper);
  }

  /**
   * Reads an agent to import.
   *
   * @param agentFilePort reads the file
   * @param agentCatalog tells which names are taken
   * @param validator finds the mistakes
   * @param providerCatalogPort configured providers
   * @param mapper result mapper
   * @return the bean
   */
  @Bean
  public PreviewAgentImportQuery previewAgentImportQuery(AgentFilePort agentFilePort,
      AgentCatalog agentCatalog, AgentValidator validator,
      ProviderCatalogPort providerCatalogPort, AgentApplicationMapper mapper) {
    return new PreviewAgentImportQueryService(
        agentFilePort, agentCatalog, validator, providerCatalogPort, mapper);
  }

  /**
   * Describes the agents in one document.
   *
   * @param agentCatalog agents of the directory
   * @param validator finds the mistakes
   * @param projectDirectoryPort tells a project from a chat
   * @param rendererPort formats the document
   * @param answerFilePort writes the file
   * @param clock time of the document
   * @param mapper result mapper
   * @return the bean
   */
  @Bean
  public DescribeAgentsQuery describeAgentsQuery(AgentCatalog agentCatalog,
      AgentValidator validator, ProjectDirectoryPort projectDirectoryPort,
      AgentsRendererPort rendererPort, AnswerFilePort answerFilePort, Clock clock,
      AgentApplicationMapper mapper) {
    return new DescribeAgentsQueryService(agentCatalog, validator, projectDirectoryPort,
        rendererPort, answerFilePort, clock, mapper);
  }

  /**
   * Deletes an agent.
   *
   * @param agentCatalog tells where the files live
   * @param catalogPort agent files
   * @return the bean
   */
  @Bean
  public DeleteAgentUseCase deleteAgentUseCase(AgentCatalog agentCatalog,
      AgentCatalogPort catalogPort) {
    return new DeleteAgentService(agentCatalog, catalogPort);
  }

  /**
   * Describes the agents of a session to the model.
   *
   * @param agentCatalog agents of the session
   * @param validator tells which of them can be used
   * @return the bean
   */
  @Bean
  public SubAgentTool subAgentTool(AgentCatalog agentCatalog, AgentValidator validator) {
    return new SubAgentTool(agentCatalog, validator);
  }

  /**
   * Runs the turns of the workflow nodes and of the agents the model calls.
   *
   * @param inspectorPort reads the arguments of the calls
   * @param settingsPort permission rules of the project
   * @param chatModelPort language model
   * @param agentEnginePort engines of the providers that drive the agent loop themselves
   * @param providerCatalogPort tells which providers those are
   * @param contextMeter measures the prompt against the context window
   * @param systemPromptBuilder builds the system prompt
   * @param policy limits of the agent loop
   * @param clock source of the time
   * @param turnMapper converts the outcome of a turn
   * @return the bean
   */
  @Bean
  public AgentTurns agentTurns(
      ToolCallInspectorPort inspectorPort, PermissionSettingsPort settingsPort,
      ChatModelPort chatModelPort, AgentEnginePort agentEnginePort,
      ProviderCatalogPort providerCatalogPort, ContextMeter contextMeter,
      SystemPromptBuilder systemPromptBuilder, AgentPolicy policy, Clock clock,
      TurnApplicationMapper turnMapper) {
    return new AgentTurns(inspectorPort, settingsPort, chatModelPort, agentEnginePort,
        providerCatalogPort, contextMeter, systemPromptBuilder, policy, clock, turnMapper);
  }

  /**
   * Limit of the agents that work at a time, from {@code harness.agent.max-parallel}.
   *
   * @param properties harness settings
   * @return the bean
   */
  @Bean
  public AgentParallelLimit agentParallelLimit(HarnessProperties properties) {
    return new AgentParallelLimit(properties.agent().maxParallel());
  }

  /**
   * Changes the limit while the harness runs.
   *
   * @param limit limit of the process
   * @return the use case
   */
  @Bean
  public SetAgentParallelUseCase setAgentParallelUseCase(AgentParallelLimit limit) {
    return new SetAgentParallelService(limit);
  }

  /**
   * Runs an agent the model calls.
   *
   * @param subAgentTool tells which agents a session can use
   * @param agentTurns runs the turns of the agent
   * @param modelCatalogPort tells what the model of the agent can do
   * @param toolExecutorPort all registered tools
   * @param inspectorPort reads the arguments of the call
   * @param approvalPort asks the user
   * @param agentEnginePort engines whose turn a cancellation interrupts
   * @param turnOutputPort presentation of the chat
   * @param cancellation cancellation of the turn of the chat
   * @param recordPort stores what the agent did
   * @param mapper builds the turn of the agent
   * @param properties harness settings with {@code harness.agent.max-depth}
   * @return the bean
   */
  @Bean
  public RunSubAgentService runSubAgentUseCase(
      SubAgentTool subAgentTool, AgentTurns agentTurns, ModelCatalogPort modelCatalogPort,
      ToolExecutorPort toolExecutorPort, ToolCallInspectorPort inspectorPort,
      ApprovalPort approvalPort, AgentEnginePort agentEnginePort, TurnOutputPort turnOutputPort,
      TurnCancellation cancellation, SubAgentRecordPort recordPort,
      AgentApplicationMapper mapper, HarnessProperties properties) {
    return new RunSubAgentService(subAgentTool, agentTurns, modelCatalogPort, toolExecutorPort,
        inspectorPort, approvalPort, agentEnginePort, turnOutputPort, cancellation,
        recordPort, mapper, properties.agent().maxDepth());
  }

  /**
   * Reads what an agent did for a chat.
   *
   * @param recordPort stored records
   * @param mapper result mapper
   * @return the query
   */
  @Bean
  public GetSubAgentHistoryQuery getSubAgentHistoryQuery(SubAgentRecordPort recordPort,
      TurnApplicationMapper mapper) {
    return new GetSubAgentHistoryQueryService(recordPort, mapper);
  }

  /**
   * Autostart switch of the agents of a session.
   *
   * @param sessionCatalogPort tells whether the session is stored
   * @param sessionSettingsPort stores the switch
   * @param mapper result mapper
   * @return the use case
   */
  @Bean
  public ToggleAgentAutostartUseCase toggleAgentAutostartUseCase(
      SessionCatalogPort sessionCatalogPort, SessionSettingsPort sessionSettingsPort,
      AgentApplicationMapper mapper) {
    return new ToggleAgentAutostartService(sessionCatalogPort, sessionSettingsPort, mapper);
  }
}
