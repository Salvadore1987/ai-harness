package dev.localllm.harness.infrastructure.out.console;

import java.util.HashMap;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.SubAgentCall;

/**
 * Labels of the called agents: the path from the first caller, {@code lead>researcher}, with a
 * number if one caller has called the same agent more than once, {@code researcher#2}. Not
 * thread-safe.
 */
class AgentLabels {

  /** Labels of the agents at work, by the id of the call. */
  private final Map<String, String> labels = new HashMap<>();
  private final Map<String, Integer> calls = new HashMap<>();

  /**
   * Names the agent of a call. The numbers of a caller start again when none of its agents works.
   *
   * @param callId id of the call
   * @param caller label of the caller, empty for the chat
   * @param agent name of the agent
   * @return the label
   */
  String add(String callId, String caller, String agent) {
    String known = labels.get(callId);
    if (known != null) {
      return known;
    }
    String path = caller.isEmpty() ? "" : caller + ">";
    if (labels.values().stream().noneMatch(label -> label.startsWith(path))) {
      calls.keySet().removeIf(called -> called.startsWith(path));
    }
    int number = calls.merge(path + agent, 1, Integer::sum);
    String label = path + agent + (number == 1 ? "" : "#" + number);
    labels.put(callId, label);
    return label;
  }

  /**
   * Tells the label of an agent and names it if {@link #add} has not.
   *
   * @param agent call of the agent
   * @param root label of the caller that no call has started, empty for the chat
   * @return the label
   */
  String of(SubAgentCall agent, String root) {
    String parent = agent.parentId();
    return add(agent.id(), parent == null ? root : labels.getOrDefault(parent, root),
        agent.agent());
  }

  /**
   * Forgets the agent of a call that has ended.
   *
   * @param callId id of the call
   * @return its label, {@code null} if the call runs no agent
   */
  @Nullable String remove(String callId) {
    return labels.remove(callId);
  }

  /**
   * Tells how many agents the chat has called side by side.
   *
   * @return the number of calls
   */
  int callsOfTheChat() {
    return calls.entrySet().stream().filter(call -> !call.getKey().contains(">"))
        .mapToInt(Map.Entry::getValue).sum();
  }
}
