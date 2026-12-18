package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.InitProjectCommand;
import dev.localllm.harness.application.dto.result.InitProjectResult;

/**
 * Creates or extends the {@code INIT.md} rules file of a project.
 */
public interface InitProjectUseCase {

  /**
   * Lets the model study the project and write its rules in an agent turn, whatever the mode of
   * the session; without tool calling creates a template instead.
   *
   * @param command session, project and model
   * @return what was done
   * @throws dev.localllm.harness.application.exception.InitRequiresProjectException in a chat
   */
  InitProjectResult execute(InitProjectCommand command);
}
