package dev.localllm.harness.infrastructure.config;

import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import dev.localllm.harness.infrastructure.out.tools.AgentTools;
import dev.localllm.harness.infrastructure.out.tools.AnswerTools;
import dev.localllm.harness.infrastructure.out.tools.ChatTools;
import dev.localllm.harness.infrastructure.out.tools.FileTools;
import dev.localllm.harness.infrastructure.out.tools.HttpTools;
import dev.localllm.harness.infrastructure.out.tools.KnowledgeTools;
import dev.localllm.harness.infrastructure.out.tools.MemoryTools;
import dev.localllm.harness.infrastructure.out.tools.PlanTools;
import dev.localllm.harness.infrastructure.out.tools.ShellTools;
import dev.localllm.harness.infrastructure.out.tools.SkillTools;

/**
 * Callbacks of the built-in {@code @Tool} methods.
 */
@Configuration(proxyBeanMethods = false)
public class ToolsConfig {

  /**
   * Built-in tools registered from their {@code @Tool} methods.
   *
   * @param fileTools file tools
   * @param shellTools {@code run_command}
   * @param httpTools {@code http_fetch}
   * @param answerTools {@code save_answer}
   * @param memoryTools {@code memory_save} and {@code memory_forget}
   * @param skillTools {@code skill}
   * @param knowledgeTools {@code knowledge_search}
   * @param chatTools {@code chat_create}
   * @param planTools {@code present_plan}
   * @param agentTools {@code agent_create}
   * @return provider of the built-in tool callbacks
   */
  @Bean
  public ToolCallbackProvider builtinToolCallbacks(
      FileTools fileTools, ShellTools shellTools, HttpTools httpTools, AnswerTools answerTools,
      MemoryTools memoryTools, SkillTools skillTools, KnowledgeTools knowledgeTools,
      ChatTools chatTools, PlanTools planTools, AgentTools agentTools) {
    return MethodToolCallbackProvider.builder()
        .toolObjects(fileTools, shellTools, httpTools, answerTools, memoryTools,
            skillTools, knowledgeTools, chatTools, planTools, agentTools)
        .build();
  }
}
