package dev.localllm.harness.adapter.anthropic.thinking;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.anthropic.models.messages.RawContentBlockDeltaEvent;
import com.anthropic.models.messages.RawContentBlockStartEvent;
import org.jspecify.annotations.Nullable;

import dev.localllm.harness.adapter.anthropic.dto.StoredBlock;

/**
 * Records the content blocks of one streamed Claude answer in the order of their indexes, so the
 * answer can be sent back exactly as it was returned.
 *
 * <p>An answer with a block type the harness does not send back (for example a server tool) is
 * marked unsupported and is not stored. Not thread-safe: the caller serializes the events.
 */
public final class ContentBlockRecorder {

  private final Map<Long, Block> blocks = new TreeMap<>();
  private boolean unsupported;

  /**
   * Starts a block.
   *
   * @param start block start event
   */
  public void start(RawContentBlockStartEvent start) {
    RawContentBlockStartEvent.ContentBlock block = start.contentBlock();
    Block recorded;
    if (block.thinking().isPresent()) {
      recorded = new Block(StoredBlock.THINKING);
      recorded.text.append(block.thinking().get().thinking());
      recorded.signature.append(block.thinking().get().signature());
    } else if (block.redactedThinking().isPresent()) {
      recorded = new Block(StoredBlock.REDACTED_THINKING);
      recorded.data = block.redactedThinking().get().data();
    } else if (block.text().isPresent()) {
      recorded = new Block(StoredBlock.TEXT);
      recorded.text.append(block.text().get().text());
    } else if (block.toolUse().isPresent()) {
      recorded = new Block(StoredBlock.TOOL_USE);
      recorded.id = block.toolUse().get().id();
      recorded.name = block.toolUse().get().name();
    } else {
      unsupported = true;
      return;
    }
    blocks.put(start.index(), recorded);
  }

  /**
   * Adds a fragment to a started block.
   *
   * @param event block delta event
   */
  public void delta(RawContentBlockDeltaEvent event) {
    Block block = blocks.get(event.index());
    if (block == null) {
      return;
    }
    event.delta().text().ifPresent(delta -> block.text.append(delta.text()));
    event.delta().thinking().ifPresent(delta -> block.text.append(delta.thinking()));
    event.delta().signature().ifPresent(delta -> block.signature.append(delta.signature()));
    event.delta().inputJson().ifPresent(delta -> block.input.append(delta.partialJson()));
  }

  /**
   * Whether the answer has reasoning that the API expects back.
   *
   * @return {@code true} if a thinking or redacted thinking block was recorded and every block
   *     can be sent back
   */
  public boolean hasThinkingToKeep() {
    return !unsupported && blocks.values().stream().anyMatch(Block::isThinking);
  }

  /**
   * The recorded blocks in order.
   *
   * @return blocks as stored
   */
  public List<StoredBlock> blocks() {
    return blocks.values().stream().map(Block::toStoredBlock).toList();
  }

  private static final class Block {

    private final String type;
    private final StringBuilder text = new StringBuilder();
    private final StringBuilder signature = new StringBuilder();
    private final StringBuilder input = new StringBuilder();
    private @Nullable String data;
    private @Nullable String id;
    private @Nullable String name;

    private Block(String type) {
      this.type = type;
    }

    private boolean isThinking() {
      return StoredBlock.THINKING.equals(type) || StoredBlock.REDACTED_THINKING.equals(type);
    }

    private StoredBlock toStoredBlock() {
      return switch (type) {
        case StoredBlock.THINKING -> new StoredBlock(
            type, text.toString(), signature.toString(), null, null, null, null);
        case StoredBlock.REDACTED_THINKING ->
            new StoredBlock(type, null, null, data, null, null, null);
        case StoredBlock.TOOL_USE -> new StoredBlock(
            type, null, null, null, id, name, input.isEmpty() ? "{}" : input.toString());
        default -> new StoredBlock(type, text.toString(), null, null, null, null, null);
      };
    }
  }
}
