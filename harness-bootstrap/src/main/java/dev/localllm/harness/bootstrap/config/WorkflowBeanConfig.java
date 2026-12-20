package dev.localllm.harness.bootstrap.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.mapper.WorkflowApplicationMapper;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.port.in.DeleteWorkflowUseCase;
import dev.localllm.harness.application.port.in.GetWorkflowQuery;
import dev.localllm.harness.application.port.in.ListWorkflowsQuery;
import dev.localllm.harness.application.port.in.SaveWorkflowUseCase;
import dev.localllm.harness.application.port.in.ValidateWorkflowQuery;
import dev.localllm.harness.application.port.out.AgentEnginePort;
import dev.localllm.harness.application.port.out.ChatModelPort;
import dev.localllm.harness.application.port.out.PermissionSettingsPort;
import dev.localllm.harness.application.port.out.ProjectDirectoryPort;
import dev.localllm.harness.application.port.out.ProviderCatalogPort;
import dev.localllm.harness.application.port.out.ToolCallInspectorPort;
import dev.localllm.harness.application.port.out.ToolExecutorPort;
import dev.localllm.harness.application.port.out.WorkflowCatalogPort;
import dev.localllm.harness.application.service.ContextMeter;
import dev.localllm.harness.application.service.DeleteWorkflowService;
import dev.localllm.harness.application.service.GetWorkflowQueryService;
import dev.localllm.harness.application.service.ListWorkflowsQueryService;
import dev.localllm.harness.application.service.NodeExecutor;
import dev.localllm.harness.application.service.SaveWorkflowService;
import dev.localllm.harness.application.service.SystemPromptBuilder;
import dev.localllm.harness.application.service.ValidateWorkflowQueryService;
import dev.localllm.harness.application.service.WorkflowCatalog;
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
   * @return the bean
   */
  @Bean
  public WorkflowValidator workflowValidator() {
    return new WorkflowValidator();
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
   * @return the bean
   */
  @Bean
  public NodeExecutor nodeExecutor(
      ToolExecutorPort toolExecutorPort, ToolCallInspectorPort inspectorPort,
      PermissionSettingsPort settingsPort, ChatModelPort chatModelPort,
      AgentEnginePort agentEnginePort, ProviderCatalogPort providerCatalogPort,
      ContextMeter contextMeter, SystemPromptBuilder systemPromptBuilder, AgentPolicy policy,
      Clock clock, TurnApplicationMapper turnMapper, WorkflowApplicationMapper workflowMapper) {
    return new NodeExecutor(toolExecutorPort, inspectorPort, settingsPort, chatModelPort,
        agentEnginePort, providerCatalogPort, contextMeter, systemPromptBuilder, policy, clock,
        turnMapper, workflowMapper);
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
}
