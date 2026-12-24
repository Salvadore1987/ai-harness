package dev.localllm.harness.infrastructure.in.cli;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;

import org.jline.terminal.Terminal;
import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.in.cli.handlers.CliErrorReporter;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Routes REPL slash commands to their handlers; failures are reported and the REPL continues.
 */
@Component
public class SlashCommandDispatcher {

  /** Names of the supported commands, used for completion. */
  public static final List<String> COMMANDS = List.of("/help", "/exit", "/clear", "/sessions",
      "/purge", "/resume", "/compact", "/context", "/save", "/export", "/provider", "/providers",
      "/model",
      "/list", "/ps", "/stop", "/think", "/mode", "/tools", "/init", "/memory", "/remember",
      "/forget", "/kb", "/agents", "/skills", "/skill");

  private static final String HELP = """
      /help                 список команд
      /exit                 выход (также Ctrl+D или дважды Ctrl+C)
      /clear                новая сессия; текущая сохраняется
      /sessions             сохранённые сессии этой директории
      /purge                удалить сессии этой директории, кроме текущей
      /resume [id]          продолжить сессию; без id — последнюю
      /compact              сжать историю: старая часть заменяется сводкой
      /context              сколько контекста занято
      /save [файл]          сохранить последний ответ в файл дословно, без перегенерации
      /export [файл]        вся сессия в markdown; --thinking — с размышлениями,
                            --no-tools — без вызовов инструментов, --memory — с памятью,
                            --agents — с работой агентов
      /provider [id]        сменить провайдера, в новой сессии; без id — список (Tab — id)
      /providers            настроенные провайдеры: вид, модель, ключ, источник, статус
      /model [имя]          сменить модель провайдера; без имени — список установленных
      /list [префикс]       модели текущего провайдера
      /ps [префикс]         модели, загруженные в память Ollama (только для ollama)
      /stop <имя|PID>       выгрузить модель из памяти Ollama (только для ollama)
      /think [on|off]       режим размышлений; без аргумента — текущее состояние
      /mode [режим]         что модели можно без вопроса: plan — только чтение, manual — спрашивать
                            перед изменениями, accept-edits — править файлы проекта, auto — всё,
                            кроме опасных команд
      /tools [префикс]      инструменты агента
      /init                 модель изучает проект и пишет его правила в INIT.md
      /init status          какие правила INIT.md действуют: ~/.harness/INIT.md и проекта
      /init --global        где лежат общие правила для всех сессий
      /memory               долговременная память: общая и этого проекта
      /memory on|off        память в промпте этой сессии: включить или выключить
      /memory export [файл] память в markdown
      /remember [--project] <текст>
                            запомнить факт: общий или, с --project, для этого проекта
      /forget <id>          забыть запись памяти по id из /memory
      /kb                   база знаний: коллекции, которые видит сессия
      /kb on|off            поиск модели в базе знаний в этой сессии
      /kb add [--project] <имя> <путь>…
                            коллекция из папок и файлов: общая или этого проекта
      /kb index <имя>       проиндексировать новые и изменённые документы
      /kb search <запрос>   найти фрагменты по смыслу
      /kb export <имя> [файл] [--format jsonl] [--no-vectors]
                            выгрузить коллекцию для другой системы
      /kb import <файл>     загрузить выгруженный архив
      /kb remove <имя>      удалить коллекцию; сами документы остаются
      /agents               агенты: общие и этого проекта
      /agents auto on|off   запуск агентов, выбранных моделью, без вопроса
      /skills               skills: общие и этого проекта
      /<skill> [аргументы]  вызвать skill; /skill <имя> [аргументы] — если имя занято командой
      @путь                 приложить файл из рабочей директории (Tab — автодополнение)
      Многострочный ввод: \\ в конце строки или Alt+Enter. Ctrl+C прерывает генерацию.""";

  private final Map<String, BiConsumer<SessionState, String>> handlers;
  private final SkillSlashCommands skillCommands;
  private final ProviderSlashCommands providerCommands;
  private final KnowledgeSlashCommands knowledgeCommands;
  private final CliErrorReporter errorReporter;
  private final Terminal terminal;

  /**
   * Creates the dispatcher.
   *
   * @param sessionCommands session-related commands
   * @param modelCommands model-related commands
   * @param providerCommands provider-related commands
   * @param agentCommands agent-related commands
   * @param projectCommands commands about the project rules
   * @param memoryCommands commands of the long-term memory
   * @param knowledgeCommands commands of the knowledge base
   * @param agentCatalogCommands commands of the described agents
   * @param skillCommands commands of the skills
   * @param errorReporter prints failures
   * @param terminal terminal to print to
   */
  public SlashCommandDispatcher(
      SessionSlashCommands sessionCommands,
      ModelSlashCommands modelCommands,
      ProviderSlashCommands providerCommands,
      AgentSlashCommands agentCommands,
      ProjectSlashCommands projectCommands,
      MemorySlashCommands memoryCommands,
      KnowledgeSlashCommands knowledgeCommands,
      AgentCatalogSlashCommands agentCatalogCommands,
      SkillSlashCommands skillCommands,
      CliErrorReporter errorReporter,
      Terminal terminal) {
    this.handlers = Map.ofEntries(
        Map.entry("/help", (session, argument) -> println(HELP)),
        Map.entry("/clear", (session, argument) -> sessionCommands.clear(session)),
        Map.entry("/sessions", (session, argument) -> sessionCommands.sessions(session)),
        Map.entry("/purge", (session, argument) -> sessionCommands.purge(session)),
        Map.entry("/resume", (session, argument) -> {
          sessionCommands.resume(session, argument);
          modelCommands.applySessionModel(session);
        }),
        Map.entry("/compact", (session, argument) -> sessionCommands.compact(session)),
        Map.entry("/context", (session, argument) -> sessionCommands.context(session)),
        Map.entry("/save", sessionCommands::save),
        Map.entry("/export", sessionCommands::export),
        Map.entry("/provider", providerCommands::provider),
        Map.entry("/providers", (session, argument) -> providerCommands.providers(session)),
        Map.entry("/model", modelCommands::model),
        Map.entry("/list", modelCommands::list),
        Map.entry("/ps", modelCommands::ps),
        Map.entry("/stop", modelCommands::stop),
        Map.entry("/think", modelCommands::think),
        Map.entry("/mode", agentCommands::mode),
        Map.entry("/tools", (session, argument) -> agentCommands.tools(argument)),
        Map.entry("/init", projectCommands::init),
        Map.entry("/memory", memoryCommands::memory),
        Map.entry("/remember", memoryCommands::remember),
        Map.entry("/forget", memoryCommands::forget),
        Map.entry("/kb", knowledgeCommands::kb),
        Map.entry("/agents", agentCatalogCommands::agents),
        Map.entry("/skills", (session, argument) -> skillCommands.skills(session)),
        Map.entry("/skill", skillCommands::skill));
    this.skillCommands = skillCommands;
    this.providerCommands = providerCommands;
    this.knowledgeCommands = knowledgeCommands;
    this.errorReporter = errorReporter;
    this.terminal = terminal;
  }

  /**
   * Executes a slash command.
   *
   * @param line input line starting with {@code /}
   * @param session CLI state, updated by the command
   * @return whether the REPL continues
   */
  public SlashOutcome dispatch(String line, SessionState session) {
    String[] parts = line.trim().split("\\s+", 2);
    String name = parts[0].toLowerCase(Locale.ROOT);
    String argument = parts.length > 1 ? parts[1].trim() : "";
    if ("/exit".equals(name) || "/quit".equals(name)) {
      return SlashOutcome.EXIT;
    }
    BiConsumer<SessionState, String> handler = handlers.get(name);
    try {
      if (handler != null) {
        handler.accept(session, argument);
      } else if (!skillCommands.call(session, name, argument)) {
        println("Неизвестная команда " + parts[0] + ". Список команд: /help, skills: /skills");
      }
    } catch (RuntimeException e) {
      errorReporter.report(e);
    }
    return SlashOutcome.CONTINUE;
  }
  /**
   * Completions of the first word: the built-in commands and the skills of the session.
   *
   * @param session CLI state
   * @return {@code /<name>} of every command and skill
   */
  public List<String> completions(SessionState session) {
    List<String> completions = new ArrayList<>(COMMANDS);
    for (String skill : skillCommands.completions(session)) {
      if (!completions.contains(skill)) {
        completions.add(skill);
      }
    }
    return completions;
  }


  /**
   * Completions of the next argument of a command: the provider ids for {@code /provider}, the
   * switch of {@code /agents}, the subcommands of {@code /kb} and the collection names after them.
   *
   * @param session CLI state
   * @param command the words before the argument, such as {@code /provider} or
   *     {@code /kb index}
   * @return candidates; empty for a command without completed arguments
   */
  public List<String> argumentCompletions(SessionState session, String command) {
    return switch (command.toLowerCase(Locale.ROOT)) {
      case "/provider" -> providerCommands.completions(session);
      case "/kb" -> KnowledgeSlashCommands.SUBCOMMANDS;
      case "/kb add", "/kb add --project", "/kb index", "/kb export", "/kb remove" ->
          knowledgeCommands.completions(session);
      default -> AgentCatalogSlashCommands.ARGUMENTS.getOrDefault(
          command.toLowerCase(Locale.ROOT), List.of());
    };
  }

  private void println(String text) {
    terminal.writer().println(text);
    terminal.writer().flush();
  }
}
