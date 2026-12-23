package dev.localllm.harness.bootstrap.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.port.in.DeleteAgentUseCase;
import dev.localllm.harness.application.port.in.GetAgentQuery;
import dev.localllm.harness.application.port.in.ListAgentsQuery;
import dev.localllm.harness.application.port.in.SaveAgentUseCase;
import dev.localllm.harness.application.port.in.ValidateAgentQuery;
import dev.localllm.harness.application.port.out.AgentCatalogPort;
import dev.localllm.harness.application.port.out.ProjectDirectoryPort;
import dev.localllm.harness.application.port.out.ProviderCatalogPort;
import dev.localllm.harness.application.port.out.WorkflowCatalogPort;
import dev.localllm.harness.application.service.AgentCatalog;
import dev.localllm.harness.application.service.AgentValidator;
import dev.localllm.harness.application.service.DeleteAgentService;
import dev.localllm.harness.application.service.GetAgentQueryService;
import dev.localllm.harness.application.service.ListAgentsQueryService;
import dev.localllm.harness.application.service.SaveAgentService;
import dev.localllm.harness.application.service.SkillCatalog;
import dev.localllm.harness.application.service.ValidateAgentQueryService;
import dev.localllm.harness.application.service.WorkflowCatalog;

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
}
