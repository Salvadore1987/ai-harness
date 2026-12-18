package dev.localllm.harness.application.service;

import java.nio.file.Path;

import dev.localllm.harness.application.dto.query.LocateProjectRulesCriteria;
import dev.localllm.harness.application.exception.InitRequiresProjectException;
import dev.localllm.harness.application.port.in.LocateProjectRulesQuery;
import dev.localllm.harness.application.port.out.InstructionsPort;

/**
 * Finds the rules file of a project; a chat has none.
 */
public class LocateProjectRulesQueryService implements LocateProjectRulesQuery {

  private final InstructionsPort instructionsPort;

  /**
   * Creates the service.
   *
   * @param instructionsPort knows where rules files are
   */
  public LocateProjectRulesQueryService(InstructionsPort instructionsPort) {
    this.instructionsPort = instructionsPort;
  }

  @Override
  public Path execute(LocateProjectRulesCriteria criteria) {
    return instructionsPort.projectFile(criteria.workingDirectory())
        .orElseThrow(() -> new InitRequiresProjectException(
            criteria.workingDirectory().toString()));
  }
}
