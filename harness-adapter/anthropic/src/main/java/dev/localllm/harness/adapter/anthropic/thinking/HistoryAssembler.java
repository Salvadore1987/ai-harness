package dev.localllm.harness.adapter.anthropic.thinking;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.Tool;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import dev.localllm.harness.adapter.anthropic.dto.StoredTurn;
import dev.localllm.harness.adapter.anthropic.mapper.ChatMessageAnthropicMapper;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.Role;

/**
 * Builds the messages of a request from the core history and decides which stored thinking is
 * sent back.
 *
 * <p>Consecutive messages of one side are merged into one API message. An assistant message with
 * a stored Claude answer is sent as the blocks the API returned, in their order. Its thinking is
 * kept only if the answer starts an API message and the digest of everything before it
 * ({@code system}, {@code tools}, earlier messages including the thinking kept there) equals the
 * digest stored with the answer. Otherwise the request before the thinking has changed since
 * Claude produced it: compaction rewrote the history, the tools or the mode changed, or earlier
 * thinking was left out. Such thinking would fail the prefix check of preserved thinking, so it
 * is left out and the answer is sent with its text and tool calls only. Thinking that is still
 * valid is never left out between two kept blocks, because a left-out block changes the digest
 * of every later one.
 */
@Component
public class HistoryAssembler {

  private final ChatMessageAnthropicMapper mapper;
  private final StoredTurnCodec codec;

  /**
   * Creates the assembler.
   *
   * @param mapper converts core messages and stored blocks into content blocks
   * @param codec reads stored answers from provider state
   */
  public HistoryAssembler(ChatMessageAnthropicMapper mapper, StoredTurnCodec codec) {
    this.mapper = mapper;
    this.codec = codec;
  }

  /**
   * Builds the messages of a request.
   *
   * @param system system prompt of the request
   * @param tools tool definitions of the request
   * @param history core history, oldest first; system messages are skipped
   * @return messages to send and the digest of the whole request prefix
   */
  public AssembledHistory assemble(String system, List<Tool> tools, List<ChatMessage> history) {
    PrefixDigest digest = new PrefixDigest(system, tools);
    List<MessageParam> params = new ArrayList<>();
    List<ContentBlockParam> pending = new ArrayList<>();
    boolean pendingAssistant = false;
    for (ChatMessage message : history) {
      if (message.role() == Role.SYSTEM) {
        continue;
      }
      boolean fromAssistant = message.role() == Role.ASSISTANT;
      List<ContentBlockParam> blocks = blocksOf(message, digest, pending, pendingAssistant);
      if (blocks.isEmpty()) {
        continue;
      }
      if (fromAssistant != pendingAssistant && !pending.isEmpty()) {
        flush(params, digest, pendingAssistant, pending);
        pending = new ArrayList<>();
      }
      pendingAssistant = fromAssistant;
      pending.addAll(blocks);
    }
    if (!pending.isEmpty()) {
      flush(params, digest, pendingAssistant, pending);
    }
    return new AssembledHistory(List.copyOf(params), digest.value());
  }

  private List<ContentBlockParam> blocksOf(ChatMessage message, PrefixDigest digest,
      List<ContentBlockParam> pending, boolean pendingAssistant) {
    Optional<StoredTurn> turn = message.role() == Role.ASSISTANT
        ? codec.decode(message.providerState()) : Optional.empty();
    if (turn.isEmpty()) {
      return mapper.toContentBlocks(message);
    }
    boolean keepThinking =
        turn.get().prefix().equals(prefixBefore(digest, pending, pendingAssistant));
    return mapper.toContentBlocks(turn.get().blocks(), keepThinking);
  }

  /**
   * Digest of the request before an assistant message that starts a new API message, or
   * {@code null} if it would continue an assistant message.
   */
  private @Nullable String prefixBefore(
      PrefixDigest digest, List<ContentBlockParam> pending, boolean pendingAssistant) {
    if (pending.isEmpty()) {
      return digest.value();
    }
    return pendingAssistant ? null : digest.valueWith(mapper.toMessageParam(false, pending));
  }

  private void flush(List<MessageParam> params, PrefixDigest digest, boolean assistant,
      List<ContentBlockParam> blocks) {
    MessageParam param = mapper.toMessageParam(assistant, blocks);
    params.add(param);
    digest.append(param);
  }

  /**
   * Messages of a request.
   *
   * @param messages alternating user and assistant messages
   * @param prefix digest of {@code system}, {@code tools} and all messages, stored with the
   *     answer to this request
   */
  public record AssembledHistory(List<MessageParam> messages, String prefix) {
  }
}
