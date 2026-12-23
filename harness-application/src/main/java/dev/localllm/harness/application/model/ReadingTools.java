package dev.localllm.harness.application.model;

import java.util.Set;

import dev.localllm.harness.application.port.in.LoadSkillQuery;
import dev.localllm.harness.application.port.in.SearchKnowledgeQuery;

/**
 * Built-in tools that only read. Any other tool may change files: also one of an MCP server, as
 * nothing tells what it does.
 */
public final class ReadingTools {

  /** Reads a web page; the only reading tool that may need the consent of the user. */
  public static final String FETCH = "http_fetch";

  /** Names of the tools. */
  public static final Set<String> NAMES = Set.of("read_file", "list_dir", "glob", "grep", FETCH,
      LoadSkillQuery.TOOL_NAME, SearchKnowledgeQuery.TOOL_NAME);

  private ReadingTools() {
  }
}
