package dev.localllm.harness.application.port.in;

import java.nio.file.Path;

import dev.localllm.harness.application.dto.query.LocateProjectRulesCriteria;

/**
 * Tells where the {@code INIT.md} rules file of a project is, before {@code /init} runs.
 */
public interface LocateProjectRulesQuery {

  /**
   * Finds the rules file of the project.
   *
   * @param criteria directory of the session
   * @return absolute path of the file, which may not exist yet
   * @throws dev.localllm.harness.application.exception.InitRequiresProjectException in a chat
   */
  Path execute(LocateProjectRulesCriteria criteria);
}
