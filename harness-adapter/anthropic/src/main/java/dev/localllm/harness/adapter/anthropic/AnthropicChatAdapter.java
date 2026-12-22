package dev.localllm.harness.adapter.anthropic;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.http.AsyncStreamResponse;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.RawContentBlockDeltaEvent;
import com.anthropic.models.messages.RawContentBlockStartEvent;
import com.anthropic.models.messages.RawMessageDeltaEvent;
import com.anthropic.models.messages.RawMessageStreamEvent;
import com.anthropic.models.messages.RefusalStopDetails;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.ThinkingConfigAdaptive;
import com.anthropic.models.messages.Tool;
import com.anthropic.models.messages.Usage;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.localllm.harness.adapter.anthropic.config.AnthropicProperties;
import dev.localllm.harness.adapter.anthropic.dto.StoredTurn;
import dev.localllm.harness.adapter.anthropic.mapper.ChatMessageAnthropicMapper;
import dev.localllm.harness.adapter.anthropic.mapper.ToolSpecAnthropicMapper;
import dev.localllm.harness.adapter.anthropic.mapper.UsageAnthropicMapper;
import dev.localllm.harness.adapter.anthropic.thinking.ContentBlockRecorder;
import dev.localllm.harness.adapter.anthropic.thinking.HistoryAssembler;
import dev.localllm.harness.adapter.anthropic.thinking.StoredTurnCodec;
import dev.localllm.harness.adapter.anthropic.toolcall.CollectedToolCalls;
import dev.localllm.harness.adapter.anthropic.toolcall.ToolInputValidator;
import dev.localllm.harness.adapter.anthropic.toolcall.ToolUseCollector;
import dev.localllm.harness.application.exception.LlmResponseException;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderState;
import dev.localllm.harness.application.model.TokenUsage;
import dev.localllm.harness.application.model.TurnStatus;

/**
 * Streams answers from the Claude Messages API through the Anthropic Java SDK.
 *
 * <p>Thinking is adaptive and cannot be turned off on current Claude models, so the thinking
 * flag of the request only controls whether the reasoning is shown: {@code display: summarized}
 * streams a readable summary, {@code omitted} streams nothing. How deeply the model thinks is the
 * {@code effort} from the settings.
 *
 * <p>Tools stream their input eagerly and are checked against their schema here. Tool calls are
 * returned only for an answer that ended normally: {@code max_tokens} cuts the answer and possibly
 * a tool input short, so it ends as {@code INTERRUPTED} without calls; a {@code refusal} is
 * reported as {@link LlmResponseException} with the refusal category.
 *
 * <p>The stream is read through the asynchronous client: the calling thread only waits for its
 * end, so a cancellation returns at once, even while the request still waits for the response
 * headers, and closes the HTTP stream. A stream that breaks after the first chunk ends as
 * {@code INTERRUPTED}, as with Ollama.
 *
 * <p>A complete answer with thinking is returned with its content blocks as provider state, so
 * the signed thinking goes back to the API with the answer in later requests; the
 * {@link HistoryAssembler} sends it only while the request before it is unchanged.
 */
public class AnthropicChatAdapter {

  private static final Logger log = LoggerFactory.getLogger(AnthropicChatAdapter.class);

  private final ProviderId provider;
  private final AnthropicClient client;
  private final AnthropicProperties properties;
  private final ChatMessageAnthropicMapper messageMapper;
  private final ToolSpecAnthropicMapper toolMapper;
  private final UsageAnthropicMapper usageMapper;
  private final ToolInputValidator toolInputValidator;
  private final AnthropicErrorTranslator errorTranslator;
  private final HistoryAssembler historyAssembler;
  private final StoredTurnCodec storedTurnCodec;
  private final Set<ActiveTurn> activeTurns = ConcurrentHashMap.newKeySet();

  /**
   * Creates the adapter.
   *
   * @param provider provider the answers come from
   * @param client Claude API client of the provider
   * @param properties Anthropic settings with the output limit and the effort
   * @param messageMapper converts the history into request messages
   * @param toolMapper converts the offered tools
   * @param usageMapper converts the token counters
   * @param toolInputValidator checks tool inputs against their schema
   * @param errorTranslator translates SDK failures
   * @param historyAssembler builds the request messages with the thinking still valid
   * @param storedTurnCodec stores answers with thinking as provider state
   */
  public AnthropicChatAdapter(
      ProviderId provider,
      AnthropicClient client,
      AnthropicProperties properties,
      ChatMessageAnthropicMapper messageMapper,
      ToolSpecAnthropicMapper toolMapper,
      UsageAnthropicMapper usageMapper,
      ToolInputValidator toolInputValidator,
      AnthropicErrorTranslator errorTranslator,
      HistoryAssembler historyAssembler,
      StoredTurnCodec storedTurnCodec) {
    this.provider = provider;
    this.client = client;
    this.properties = properties;
    this.messageMapper = messageMapper;
    this.toolMapper = toolMapper;
    this.usageMapper = usageMapper;
    this.toolInputValidator = toolInputValidator;
    this.errorTranslator = errorTranslator;
    this.historyAssembler = historyAssembler;
    this.storedTurnCodec = storedTurnCodec;
  }

  /**
   * Generates the next assistant message, blocking until the stream ends.
   *
   * @param request model, history, thinking flag and tools
   * @param chunkConsumer receives every thinking and content fragment as it arrives
   * @return the outcome of the turn
   * @throws LlmResponseException if the model refused to answer or the request failed
   */
  public ChatCompletion stream(ChatRequest request, Consumer<ChatChunk> chunkConsumer) {
    long startedAt = System.nanoTime();
    ActiveTurn turn = new ActiveTurn();
    String system = messageMapper.toSystemPrompt(request.messages());
    List<Tool> tools = toolMapper.toTools(request.tools());
    HistoryAssembler.AssembledHistory history =
        historyAssembler.assemble(system, tools, request.messages());
    TurnAccumulator accumulator = new TurnAccumulator(chunkConsumer,
        new ToolUseCollector(request.tools(), toolInputValidator), history.prefix());
    Optional<Throwable> failure;
    activeTurns.add(turn);
    try {
      AsyncStreamResponse<RawMessageStreamEvent> response = client.async().messages()
          .createStreaming(params(request, system, tools, history.messages()));
      turn.attach(response);
      response.subscribe(new AsyncStreamResponse.Handler<RawMessageStreamEvent>() {
        @Override
        public void onNext(RawMessageStreamEvent event) {
          accumulator.accept(event);
        }

        @Override
        public void onComplete(Optional<Throwable> error) {
          turn.finish(error);
        }
      });
      failure = turn.awaitEnd();
    } catch (RuntimeException e) {
      failure = Optional.of(e);
    } finally {
      activeTurns.remove(turn);
    }
    accumulator.seal();
    if (turn.cancelled().get()) {
      return accumulator.complete(TurnStatus.CANCELLED, startedAt);
    }
    if (failure.isPresent()) {
      if (!accumulator.hasReceivedChunks()) {
        throw errorTranslator.translateStreamFailure(failure.get(), request.model());
      }
      log.error("Claude stream for model {} broke after a partial answer", request.model(),
          failure.get());
      return accumulator.complete(TurnStatus.INTERRUPTED, startedAt);
    }
    return accumulator.complete(endStatus(accumulator, request.model()), startedAt);
  }

  /**
   * Cancels every running stream; the blocked {@link #stream} calls then return with status
   * {@code CANCELLED}.
   */
  public void cancelActive() {
    activeTurns.forEach(ActiveTurn::cancel);
  }

  private MessageCreateParams params(ChatRequest request, String system, List<Tool> tools,
      List<MessageParam> messages) {
    MessageCreateParams.Builder builder = MessageCreateParams.builder()
        .model(request.model())
        .maxTokens(properties.maxTokens())
        .messages(messages)
        .thinking(ThinkingConfigAdaptive.builder()
            .display(request.thinkingEnabled()
                ? ThinkingConfigAdaptive.Display.SUMMARIZED
                : ThinkingConfigAdaptive.Display.OMITTED)
            .build())
        .outputConfig(OutputConfig.builder()
            .effort(OutputConfig.Effort.of(properties.effort().name().toLowerCase(Locale.ROOT)))
            .build());
    if (!system.isEmpty()) {
      builder.system(system);
    }
    tools.forEach(builder::addTool);
    return builder.build();
  }

  private TurnStatus endStatus(TurnAccumulator accumulator, String model) {
    StopReason stopReason = accumulator.stopReason();
    if (stopReason == null) {
      if (!accumulator.hasReceivedChunks()) {
        throw new LlmResponseException(provider, ProviderKind.ANTHROPIC,
            "Claude API stream for model " + model + " ended without an answer");
      }
      log.error("Claude stream for model {} ended without a stop reason", model);
      return TurnStatus.INTERRUPTED;
    }
    if (StopReason.REFUSAL.equals(stopReason)) {
      throw new LlmResponseException(
          provider, ProviderKind.ANTHROPIC, refusalMessage(accumulator.refusal()));
    }
    if (StopReason.MAX_TOKENS.equals(stopReason)
        || StopReason.MODEL_CONTEXT_WINDOW_EXCEEDED.equals(stopReason)) {
      log.warn("Claude answer of model {} was cut short: {}", model, stopReason.asString());
      return TurnStatus.INTERRUPTED;
    }
    return TurnStatus.COMPLETED;
  }

  private static String refusalMessage(@Nullable RefusalStopDetails details) {
    StringBuilder message = new StringBuilder("Claude declined the request");
    if (details != null) {
      details.category().ifPresent(
          category -> message.append(" (category: ").append(category.asString()).append(')'));
      details.explanation().ifPresent(explanation -> message.append(": ").append(explanation));
    }
    return message.toString();
  }

  private static final class ActiveTurn {

    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final CompletableFuture<Optional<Throwable>> end = new CompletableFuture<>();
    private final AtomicReference<@Nullable AsyncStreamResponse<RawMessageStreamEvent>>
        response = new AtomicReference<>();

    private AtomicBoolean cancelled() {
      return cancelled;
    }

    private void attach(AsyncStreamResponse<RawMessageStreamEvent> stream) {
      response.set(stream);
      if (cancelled.get()) {
        stream.close();
      }
    }

    private void finish(Optional<Throwable> error) {
      end.complete(error);
    }

    /** Waits until the stream ends, fails or is cancelled. */
    private Optional<Throwable> awaitEnd() {
      try {
        return end.get();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        cancel();
        return Optional.empty();
      } catch (ExecutionException e) {
        return Optional.of(e.getCause() == null ? e : e.getCause());
      }
    }

    private void cancel() {
      cancelled.set(true);
      end.complete(Optional.empty());
      AsyncStreamResponse<RawMessageStreamEvent> stream = response.get();
      if (stream != null) {
        stream.close();
      }
    }
  }

  private final class TurnAccumulator {

    private final Consumer<ChatChunk> chunkConsumer;
    private final ToolUseCollector toolCalls;
    private final String prefix;
    private final ContentBlockRecorder blocks = new ContentBlockRecorder();
    private final StringBuilder content = new StringBuilder();
    private @Nullable Usage startUsage;
    private long outputTokens;
    private @Nullable StopReason stopReason;
    private @Nullable RefusalStopDetails refusal;
    private boolean receivedChunks;
    private boolean sealed;

    private TurnAccumulator(
        Consumer<ChatChunk> chunkConsumer, ToolUseCollector toolCalls, String prefix) {
      this.chunkConsumer = chunkConsumer;
      this.toolCalls = toolCalls;
      this.prefix = prefix;
    }

    /** Called on a thread of the SDK; events after the turn has ended are dropped. */
    private synchronized void accept(RawMessageStreamEvent event) {
      if (sealed) {
        return;
      }
      event.messageStart().ifPresent(start -> startUsage = start.message().usage());
      event.contentBlockStart().ifPresent(this::acceptBlockStart);
      event.contentBlockDelta().ifPresent(this::acceptDelta);
      event.messageDelta().ifPresent(this::acceptMessageDelta);
    }

    private void acceptBlockStart(RawContentBlockStartEvent start) {
      blocks.start(start);
      start.contentBlock().toolUse().ifPresent(toolUse -> {
        receivedChunks = true;
        toolCalls.start(start.index(), toolUse.id(), toolUse.name());
      });
    }

    private void acceptDelta(RawContentBlockDeltaEvent event) {
      blocks.delta(event);
      event.delta().text().ifPresent(delta -> {
        content.append(delta.text());
        emit(new ChatChunk.Content(delta.text()));
      });
      event.delta().thinking().ifPresent(delta -> emit(new ChatChunk.Thinking(delta.thinking())));
      event.delta().inputJson().ifPresent(
          delta -> toolCalls.append(event.index(), delta.partialJson()));
    }

    private void acceptMessageDelta(RawMessageDeltaEvent event) {
      outputTokens = event.usage().outputTokens();
      event.delta().stopReason().ifPresent(reason -> stopReason = reason);
      event.delta().stopDetails().ifPresent(details -> refusal = details);
    }

    private void emit(ChatChunk chunk) {
      if (!chunk.text().isEmpty()) {
        receivedChunks = true;
        chunkConsumer.accept(chunk);
      }
    }

    private synchronized void seal() {
      sealed = true;
    }

    private synchronized boolean hasReceivedChunks() {
      return receivedChunks;
    }

    private synchronized @Nullable StopReason stopReason() {
      return stopReason;
    }

    private synchronized @Nullable RefusalStopDetails refusal() {
      return refusal;
    }

    private synchronized ChatCompletion complete(TurnStatus status, long startedAt) {
      TokenUsage usage = startUsage == null
          ? TokenUsage.EMPTY : usageMapper.toTokenUsage(startUsage, outputTokens);
      Duration elapsed = Duration.ofNanos(System.nanoTime() - startedAt);
      if (status != TurnStatus.COMPLETED) {
        return new ChatCompletion(content.toString(), status, usage, elapsed);
      }
      CollectedToolCalls collected = toolCalls.hasCalls()
          ? toolCalls.finish() : new CollectedToolCalls(List.of(), null);
      return new ChatCompletion(content.toString(), status, usage, elapsed, collected.calls(),
          collected.error(), collected.error() == null ? providerState() : null);
    }

    /**
     * The answer as it must be sent back: only a complete answer with thinking whose tool
     * calls were all read is stored, because its blocks are replayed as they are.
     */
    private @Nullable ProviderState providerState() {
      if (!blocks.hasThinkingToKeep()) {
        return null;
      }
      return storedTurnCodec.encode(
          new StoredTurn(StoredTurnCodec.VERSION, prefix, blocks.blocks()));
    }
  }
}
