package dev.localllm.harness.bootstrap.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.mapper.WorkflowApplicationMapper;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.port.in.CancelWorkflowRunUseCase;
import dev.localllm.harness.application.port.in.DecideWorkflowNodeUseCase;
import dev.localllm.harness.application.port.in.DeleteWorkflowRunUseCase;
import dev.localllm.harness.application.port.in.DeleteWorkflowUseCase;
import dev.localllm.harness.application.port.in.ExecuteWorkflowRunUseCase;
import dev.localllm.harness.application.port.in.GetWorkflowQuery;
import dev.localllm.harness.application.port.in.GetWorkflowRunQuery;
import dev.localllm.harness.application.port.in.ListWorkflowRunsQuery;
import dev.localllm.harness.application.port.in.ListWorkflowsQuery;
import dev.localllm.harness.application.port.in.ResumeWorkflowRunUseCase;
import dev.localllm.harness.application.port.in.SaveWorkflowUseCase;
import dev.localllm.harness.application.port.in.StartWorkflowRunUseCase;
import dev.localllm.harness.application.port.in.ValidateWorkflowQuery;
import dev.localllm.harness.application.port.out.AgentEnginePort;
import dev.localllm.harness.application.port.out.ChatModelPort;
import dev.localllm.harness.application.port.out.ModelCatalogPort;
import dev.localllm.harness.application.port.out.PermissionSettingsPort;
import dev.localllm.harness.application.port.out.ProjectDirectoryPort;
import dev.localllm.harness.application.port.out.ProviderCatalogPort;
import dev.localllm.harness.application.port.out.ToolCallInspectorPort;
import dev.localllm.harness.application.port.out.ToolExecutorPort;
import dev.localllm.harness.application.port.out.WorkflowCatalogPort;
import dev.localllm.harness.application.port.out.WorkflowOutputPort;
import dev.localllm.harness.application.port.out.WorkflowRunPort;
import dev.localllm.harness.application.service.AgentCatalog;
import dev.localllm.harness.application.service.AgentValidator;
import dev.localllm.harness.application.service.CancelWorkflowRunService;
import dev.localllm.harness.application.service.ContextMeter;
import dev.localllm.harness.application.service.DecideWorkflowNodeService;
import dev.localllm.harness.application.service.DeleteWorkflowRunService;
import dev.localllm.harness.application.service.DeleteWorkflowService;
import dev.localllm.harness.application.service.ExecuteWorkflowRunService;
import dev.localllm.harness.application.service.GetWorkflowQueryService;
import dev.localllm.harness.application.service.GetWorkflowRunQueryService;
import dev.localllm.harness.application.service.KnowledgeCatalog;
import dev.localllm.harness.application.service.ListWorkflowRunsQueryService;
import dev.localllm.harness.application.service.ListWorkflowsQueryService;
import dev.localllm.harness.application.service.NodeExecutor;
import dev.localllm.harness.application.service.ResumeWorkflowRunService;
import dev.localllm.harness.application.service.SaveWorkflowService;
import dev.localllm.harness.application.service.StartWorkflowRunService;
import dev.localllm.harness.application.service.SystemPromptBuilder;
import dev.localllm.harness.application.service.TurnCancellation;
import dev.localllm.harness.application.service.ValidateWorkflowQueryService;
import dev.localllm.harness.application.service.WorkflowCatalog;
import dev.localllm.harness.application.service.WorkflowPreflight;
import dev.localllm.harness.application.service.WorkflowRunSlot;
import dev.localllm.harness.application.service.WorkflowRunner;
import dev.localllm.harness.application.service.WorkflowValidator;

/**
 * Wires the workflow use cases: the application core has no Spring annotations.
 */
@Configuration(proxyBeanMethods = false)
public class WorkflowBeanConfig {

  /**
   * Tells where the workflows of a session live.
   *
   * @param projectDirectoryPort tells a project from a chat
   * @return the bean
   */
  @Bean
  public WorkflowCatalog workflowCatalog(ProjectDirectoryPort projectDirectoryPort) {
    return new WorkflowCatalog(projectDirectoryPort);
  }

  /**
   * Checks the rules of a workflow.
   *
   * @param agentCatalog finds the agents the nodes name
   * @param agentValidator finds the mistakes of those agents
   * @return the bean
   */
  @Bean
  public WorkflowValidator workflowValidator(AgentCatalog agentCatalog,
      AgentValidator agentValidator) {
    return new WorkflowValidator(agentCatalog, agentValidator);
  }

  /**
   * Runs the agent nodes of the workflows.
   *
   * @param toolExecutorPort all registered tools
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
   * @param workflowMapper builds the turns of a node
   * @param agentMapper builds the profile of a node
   * @return the bean
   */
  @Bean
  public NodeExecutor nodeExecutor(
      ToolExecutorPort toolExecutorPort, ToolCallInspectorPort inspectorPort,
      PermissionSettingsPort settingsPort, ChatModelPort chatModelPort,
      AgentEnginePort agentEnginePort, ProviderCatalogPort providerCatalogPort,
      ContextMeter contextMeter, SystemPromptBuilder systemPromptBuilder, AgentPolicy policy,
      Clock clock, TurnApplicationMapper turnMapper, WorkflowApplicationMapper workflowMapper,
      AgentApplicationMapper agentMapper) {
    return new NodeExecutor(toolExecutorPort, inspectorPort, settingsPort, chatModelPort,
        agentEnginePort, providerCatalogPort, contextMeter, systemPromptBuilder, policy, clock,
        turnMapper, workflowMapper, agentMapper);
  }

  /**
   * Lists the workflows.
   *
   * @param workflowCatalog tells where the files live
   * @param catalogPort workflow files
   * @param validator finds the mistakes
   * @param mapper result mapper
   * @return the bean
   */
  @Bean
  public ListWorkflowsQuery listWorkflowsQuery(
      WorkflowCatalog workflowCatalog, WorkflowCatalogPort catalogPort,
      WorkflowValidator validator, WorkflowApplicationMapper mapper) {
    return new ListWorkflowsQueryService(workflowCatalog, catalogPort, validator, mapper);
  }

  /**
   * Reads a workflow.
   *
   * @param workflowCatalog tells where the files live
   * @param catalogPort workflow files
   * @param validator finds the mistakes
   * @param mapper result mapper
   * @return the bean
   */
  @Bean
  public GetWorkflowQuery getWorkflowQuery(
      WorkflowCatalog workflowCatalog, WorkflowCatalogPort catalogPort,
      WorkflowValidator validator, WorkflowApplicationMapper mapper) {
    return new GetWorkflowQueryService(workflowCatalog, catalogPort, validator, mapper);
  }

  /**
   * Checks a workflow.
   *
   * @param validator finds the mistakes
   * @return the bean
   */
  @Bean
  public ValidateWorkflowQuery validateWorkflowQuery(WorkflowValidator validator) {
    return new ValidateWorkflowQueryService(validator);
  }

  /**
   * Writes a workflow.
   *
   * @param workflowCatalog tells where the files live
   * @param catalogPort workflow files
   * @param validator finds the mistakes
   * @param mapper result mapper
   * @return the bean
   */
  @Bean
  public SaveWorkflowUseCase saveWorkflowUseCase(
      WorkflowCatalog workflowCatalog, WorkflowCatalogPort catalogPort,
      WorkflowValidator validator, WorkflowApplicationMapper mapper) {
    return new SaveWorkflowService(workflowCatalog, catalogPort, validator, mapper);
  }

  /**
   * Deletes a workflow.
   *
   * @param workflowCatalog tells where the files live
   * @param catalogPort workflow files
   * @return the bean
   */
  @Bean
  public DeleteWorkflowUseCase deleteWorkflowUseCase(
      WorkflowCatalog workflowCatalog, WorkflowCatalogPort catalogPort) {
    return new DeleteWorkflowService(workflowCatalog, catalogPort);
  }

  /**
   * Checks that a workflow can run.
   *
   * @param validator finds the mistakes of the graph
   * @param providerCatalogPort tells which providers can be used
   * @param modelCatalogPort tells what the models can do
   * @param toolExecutorPort all registered tools
   * @param knowledgeCatalog collections of the project
   * @param agentMapper builds the profiles of the nodes
   * @return the bean
   */
  @Bean
  public WorkflowPreflight workflowPreflight(
      WorkflowValidator validator, ProviderCatalogPort providerCatalogPort,
      ModelCatalogPort modelCatalogPort, ToolExecutorPort toolExecutorPort,
      KnowledgeCatalog knowledgeCatalog, AgentApplicationMapper agentMapper) {
    return new WorkflowPreflight(validator, providerCatalogPort, modelCatalogPort,
        toolExecutorPort, knowledgeCatalog, agentMapper);
  }

  /**
   * Holds the single run of the process.
   *
   * @param runPort stored runs
   * @param chatModelPort language model whose active streams are cancelled
   * @param agentEnginePort agent engine whose turn is interrupted
   * @param cancellation counts the running turns of the process
   * @return the bean
   */
  @Bean
  public WorkflowRunSlot workflowRunSlot(
      WorkflowRunPort runPort, ChatModelPort chatModelPort, AgentEnginePort agentEnginePort,
      TurnCancellation cancellation) {
    return new WorkflowRunSlot(runPort, chatModelPort, agentEnginePort, cancellation);
  }

  /**
   * Moves a run from node to node.
   *
   * @param slot the run of this process
   * @param nodeExecutor runs the agents
   * @param runPort stored runs
   * @param outputPort presents the run
   * @param clock source of the time
   * @return the bean
   */
  @Bean
  public WorkflowRunner workflowRunner(
      WorkflowRunSlot slot, NodeExecutor nodeExecutor, WorkflowRunPort runPort,
      WorkflowOutputPort outputPort, Clock clock) {
    return new WorkflowRunner(slot, nodeExecutor, runPort, outputPort, clock);
  }

  /**
   * Checks a workflow and stores its new run.
   *
   * @param workflowCatalog tells where the files live
   * @param catalogPort workflow files
   * @param preflight checks that the workflow can run
   * @param slot the run of this process
   * @param clock source of the time
   * @return the bean
   */
  @Bean
  public StartWorkflowRunUseCase startWorkflowRunUseCase(
      WorkflowCatalog workflowCatalog, WorkflowCatalogPort catalogPort,
      WorkflowPreflight preflight, WorkflowRunSlot slot, Clock clock) {
    return new StartWorkflowRunService(workflowCatalog, catalogPort, preflight, slot, clock);
  }

  /**
   * Lets a stopped run go on from its unfinished nodes.
   *
   * @param workflowCatalog tells where the files live
   * @param catalogPort workflow files
   * @param preflight checks that a reloaded workflow can run
   * @param slot the run of this process
   * @return the bean
   */
  @Bean
  public ResumeWorkflowRunUseCase resumeWorkflowRunUseCase(
      WorkflowCatalog workflowCatalog, WorkflowCatalogPort catalogPort,
      WorkflowPreflight preflight, WorkflowRunSlot slot) {
    return new ResumeWorkflowRunService(workflowCatalog, catalogPort, preflight, slot);
  }

  /**
   * Stores the decision of the user and lets the run go on.
   *
   * @param slot the run of this process
   * @param clock source of the time
   * @return the bean
   */
  @Bean
  public DecideWorkflowNodeUseCase decideWorkflowNodeUseCase(
      WorkflowRunSlot slot, Clock clock) {
    return new DecideWorkflowNodeService(slot, clock);
  }

  /**
   * Runs the nodes of a prepared run.
   *
   * @param runner moves the run from node to node
   * @param mapper builds the result
   * @return the bean
   */
  @Bean
  public ExecuteWorkflowRunUseCase executeWorkflowRunUseCase(
      WorkflowRunner runner, WorkflowApplicationMapper mapper) {
    return new ExecuteWorkflowRunService(runner, mapper);
  }

  /**
   * Cancels the run of this process, or a stored one that waits for a decision.
   *
   * @param slot the run of this process
   * @param runPort stored runs
   * @param clock source of the time
   * @return the bean
   */
  @Bean
  public CancelWorkflowRunUseCase cancelWorkflowRunUseCase(
      WorkflowRunSlot slot, WorkflowRunPort runPort, Clock clock) {
    return new CancelWorkflowRunService(slot, runPort, clock);
  }

  /**
   * Deletes a run with its feed.
   *
   * @param runPort stored runs
   * @return the bean
   */
  @Bean
  public DeleteWorkflowRunUseCase deleteWorkflowRunUseCase(
      WorkflowRunPort runPort) {
    return new DeleteWorkflowRunService(runPort);
  }

  /**
   * Reads a run with its feed.
   *
   * @param runPort stored runs
   * @return the bean
   */
  @Bean
  public GetWorkflowRunQuery getWorkflowRunQuery(
      WorkflowRunPort runPort) {
    return new GetWorkflowRunQueryService(runPort);
  }

  /**
   * Lists the runs of a directory.
   *
   * @param runPort stored runs
   * @param mapper builds the result
   * @return the bean
   */
  @Bean
  public ListWorkflowRunsQuery listWorkflowRunsQuery(
      WorkflowRunPort runPort, WorkflowApplicationMapper mapper) {
    return new ListWorkflowRunsQueryService(runPort, mapper);
  }
}
