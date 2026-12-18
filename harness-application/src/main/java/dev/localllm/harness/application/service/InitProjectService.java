package dev.localllm.harness.application.service;

import java.nio.file.Path;

import dev.localllm.harness.application.dto.command.InitProjectCommand;
import dev.localllm.harness.application.dto.command.RunAgentTurnCommand;
import dev.localllm.harness.application.dto.result.InitProjectResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.InitOutcome;
import dev.localllm.harness.application.port.in.InitProjectUseCase;
import dev.localllm.harness.application.port.in.LocateProjectRulesQuery;
import dev.localllm.harness.application.port.in.RunAgentTurnUseCase;
import dev.localllm.harness.application.port.out.InstructionsPort;

/**
 * Writes the {@code INIT.md} rules of a project.
 *
 * <p>A model that can call tools studies the project in an agent turn with a built-in request
 * and writes the file; an existing file is extended, the rules of the user stay. The turn is a
 * regular turn of the session, stored in its history. A model without tool calling gets no
 * request: a template with empty sections is created, an existing file is kept.
 */
public class InitProjectService implements InitProjectUseCase {

  /** Beginning of the request, which also becomes the title of a new session. */
  static final String REQUEST_PREFIX = "/init — ";

  private static final String REQUEST = REQUEST_PREFIX + """
      study this project and write its rules file %s for your future sessions here.
      Explore briefly before writing: list the top-level directories, read the build files \
      (build.gradle.kts, pom.xml, package.json, Makefile and the like), the README and the index \
      of the docs, and one or two typical source and test files. Call several tools in one step \
      and stop exploring after about ten calls: the file is a summary, not a survey of every \
      module. Do not change any other file.
      Write concise Markdown in the language of the project documentation, with exactly these \
      sections in this order. A heading holds only its title, translated into that language; \
      what a section is for is not part of the heading:
      1. Project, level 1 heading: what it is and its main parts.
      2. Build and run: exact commands to build, run, test and check the code.
      3. Structure: modules and directories and what they hold.
      4. Conventions: code style, naming, architecture and test rules seen in the code.
      5. Do not: things the code or the docs say to avoid.
      Sections 2 to 5 have level 2 headings. For documentation in Russian the headings are \
      "# Проект", "## Сборка и запуск", "## Структура", "## Соглашения" and "## Нельзя".
      Keep it under about 150 lines and write facts you saw, not guesses. This request is only \
      about writing the file: do not copy its instructions into the file.
      %s
      When done, answer with a short summary of what you wrote.""";
  private static final String CREATE = "The file does not exist yet: create it with write_file.";
  private static final String EXTEND = """
      The file already exists: read it first, keep every rule in it, and only add what is \
      missing or fix outdated facts with edit_file.""";
  private static final String TEMPLATE = """
      # Проект

      Что это за проект и из каких частей он состоит.

      ## Сборка и запуск

      Команды сборки, запуска, тестов и проверок.

      ## Структура

      Модули и папки, что в них лежит.

      ## Соглашения

      Стиль кода, именование, архитектура, правила тестов.

      ## Нельзя

      Чего избегать в этом проекте.
      """;

  private final InstructionsPort instructionsPort;
  private final LocateProjectRulesQuery locateProjectRulesQuery;
  private final RunAgentTurnUseCase runAgentTurnUseCase;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param instructionsPort checks and writes the rules file
   * @param locateProjectRulesQuery finds the rules file of the project
   * @param runAgentTurnUseCase runs the turn that studies the project
   * @param mapper builds the agent command and the result
   */
  public InitProjectService(InstructionsPort instructionsPort,
      LocateProjectRulesQuery locateProjectRulesQuery, RunAgentTurnUseCase runAgentTurnUseCase,
      TurnApplicationMapper mapper) {
    this.instructionsPort = instructionsPort;
    this.locateProjectRulesQuery = locateProjectRulesQuery;
    this.runAgentTurnUseCase = runAgentTurnUseCase;
    this.mapper = mapper;
  }

  @Override
  public InitProjectResult execute(InitProjectCommand command) {
    Path file = locateProjectRulesQuery.execute(
        mapper.toLocateProjectRulesCriteria(command));
    boolean exists = instructionsPort.exists(file);
    if (command.toolsSupported()) {
      String request = REQUEST.formatted(file, exists ? EXTEND : CREATE);
      RunAgentTurnCommand turn = mapper.toRunAgentTurnCommand(command, request);
      TurnResult result = runAgentTurnUseCase.execute(turn);
      return mapper.toInitProjectResult(InitOutcome.AGENT_TURN, file, result);
    }
    if (exists) {
      return mapper.toInitProjectResult(InitOutcome.FILE_KEPT, file, null);
    }
    instructionsPort.write(file, TEMPLATE);
    return mapper.toInitProjectResult(InitOutcome.TEMPLATE_CREATED, file, null);
  }
}
