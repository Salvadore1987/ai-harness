package dev.localllm.harness.adapter.openai;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import com.openai.client.OpenAIClient;
import com.openai.core.JsonArray;
import com.openai.core.JsonField;
import com.openai.core.JsonObject;
import com.openai.core.JsonString;
import com.openai.core.JsonValue;
import com.openai.core.http.AsyncStreamResponse;
import com.openai.models.ReasoningEffort;
import com.openai.models.chat.completions.ChatCompletionChunk;
import com.openai.models.chat.completions.ChatCompletionCreateParams;
import com.openai.models.chat.completions.ChatCompletionStreamOptions;
import com.openai.models.completions.CompletionUsage;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.localllm.harness.adapter.openai.config.OpenAiProperties;
import dev.localllm.harness.adapter.openai.mapper.ChatMessageOpenAiMapper;
import dev.localllm.harness.adapter.openai.mapper.ToolSpecOpenAiMapper;
import dev.localllm.harness.adapter.openai.mapper.UsageOpenAiMapper;
import dev.localllm.harness.adapter.openai.preset.OpenAiPreset;
import dev.localllm.harness.adapter.openai.toolcall.CollectedToolCalls;
import dev.localllm.harness.adapter.openai.toolcall.ToolCallCollector;
import dev.localllm.harness.adapter.openai.toolcall.ToolArgumentsValidator;
import dev.localllm.harness.application.exception.LlmResponseException;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.ProviderState;
import dev.localllm.harness.application.model.TokenUsage;
import dev.localllm.harness.application.model.TurnStatus;

/**
 * Streams answers from an OpenAI-compatible Chat Completions API through the OpenAI Java SDK.
 *
 * <p>Reasoning arrives in a field the protocol does not define: {@code reasoning_content}
 * (DeepSeek, Kimi, Grok and others) or {@code reasoning} (OpenRouter, Ollama), or, from Mistral,
 * as {@code thinking} parts of a content list. It is shown as thinking when the request asks for
 * thinking, and goes back to the API only if the preset says the API needs it: then it is kept
 * in the {@link ProviderState} of the answer. A model the provider configuration marks as
 * reasoning gets the {@code reasoning_effort} of the settings, moved to the nearest value the API
 * accepts.
 *
 * <p>Tool calls arrive in fragments by index and are read once the answer is complete, then
 * checked against their schema. They are returned only for an answer that ended normally:
 * {@code length} cuts the answer and possibly the arguments short, so it ends as
 * {@code INTERRUPTED} without calls; a {@code content_filter} end or a refusal is reported as
 * {@link LlmResponseException}.
 *
 * <p>The stream is read through the asynchronous client: the calling thread only waits for its
 * end, so a cancellation returns at once, even while the request still waits for the response
 * headers, and closes the HTTP stream. A stream that breaks after the first chunk ends as
 * {@code INTERRUPTED}.
 */
public class OpenAiChatAdapter {

  private static final Logger log = LoggerFactory.getLogger(OpenAiChatAdapter.class);

  /** Fields of a delta that carry the reasoning, as the APIs name it. */
  private static final List<String> REASONING_FIELDS = List.of("reasoning_content", "reasoning");

  private static final String LENGTH = "length";
  private static final String CONTENT_FILTER = "content_filter";

  private final ProviderId provider;
  private final OpenAIClient client;
  private final OpenAiProperties properties;
  private final OpenAiPreset preset;
  private final Set<String> reasoningModels;
  private final ChatMessageOpenAiMapper messageMapper;
  private final ToolSpecOpenAiMapper toolMapper;
  private final UsageOpenAiMapper usageMapper;
  private final ToolArgumentsValidator toolArgumentsValidator;
  private final OpenAiErrorTranslator errorTranslator;
  private final AtomicReference<@Nullable ActiveTurn> activeTurn = new AtomicReference<>();

  /**
   * Creates the adapter.
   *
   * @param provider provider the answers come from
   * @param client API client of the provider
   * @param properties settings with the output limit and the reasoning effort
   * @param preset preset of the provider, with the deviations of its API; the custom preset
   *     for a provider without a known one
   * @param models models of the provider configuration; those marked as reasoning get the
   *     reasoning effort
   * @param messageMapper converts the history into request messages
   * @param toolMapper converts the offered tools
   * @param usageMapper converts the token counters
   * @param toolArgumentsValidator checks tool arguments against their schema
   * @param errorTranslator translates SDK failures
   */
  public OpenAiChatAdapter(
      ProviderId provider,
      OpenAIClient client,
      OpenAiProperties properties,
      OpenAiPreset preset,
      List<ProviderModel> models,
      ChatMessageOpenAiMapper messageMapper,
      ToolSpecOpenAiMapper toolMapper,
      UsageOpenAiMapper usageMapper,
      ToolArgumentsValidator toolArgumentsValidator,
      OpenAiErrorTranslator errorTranslator) {
    this.provider = provider;
    this.client = client;
    this.properties = properties;
    this.preset = preset;
    this.reasoningModels = Set.copyOf(models.stream()
        .filter(ProviderModel::reasoning)
        .map(ProviderModel::name)
        .toList());
    this.messageMapper = messageMapper;
    this.toolMapper = toolMapper;
    this.usageMapper = usageMapper;
    this.toolArgumentsValidator = toolArgumentsValidator;
    this.errorTranslator = errorTranslator;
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
    activeTurn.set(turn);
    TurnAccumulator accumulator = new TurnAccumulator(chunkConsumer, request.thinkingEnabled(),
        new ToolCallCollector(request.tools(), toolArgumentsValidator));
    Optional<Throwable> failure;
    try {
      AsyncStreamResponse<ChatCompletionChunk> response =
          client.async().chat().completions().createStreaming(params(request));
      turn.attach(response);
      response.subscribe(new AsyncStreamResponse.Handler<ChatCompletionChunk>() {
        @Override
        public void onNext(ChatCompletionChunk chunk) {
          accumulator.accept(chunk);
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
      activeTurn.compareAndSet(turn, null);
    }
    accumulator.seal();
    if (turn.cancelled().get()) {
      return accumulator.complete(TurnStatus.CANCELLED, startedAt);
    }
    if (failure.isPresent()) {
      if (!accumulator.hasReceivedChunks()) {
        throw errorTranslator.translateStreamFailure(failure.get(), request.model());
      }
      log.error("Stream of provider {} for model {} broke after a partial answer", provider,
          request.model(), failure.get());
      return accumulator.complete(TurnStatus.INTERRUPTED, startedAt);
    }
    return accumulator.complete(endStatus(accumulator, request.model()), startedAt);
  }

  /**
   * Cancels the running stream, if any; the blocked {@link #stream} call then returns with
   * status {@code CANCELLED}.
   */
  public void cancelActive() {
    ActiveTurn turn = activeTurn.get();
    if (turn != null) {
      turn.cancel();
    }
  }

  private ChatCompletionCreateParams params(ChatRequest request) {
    ChatCompletionCreateParams.Builder builder = ChatCompletionCreateParams.builder()
        .model(request.model())
        .messages(messageMapper.toMessages(
            request.messages(), preset.replaysReasoning() ? provider : null));
    if (preset.streamUsage()) {
      builder.streamOptions(ChatCompletionStreamOptions.builder().includeUsage(true).build());
    }
    if (properties.maxTokens() > 0) {
      if (preset.preset().maxCompletionTokens()) {
        builder.maxCompletionTokens(properties.maxTokens());
      } else {
        // Sent as a plain field: the SDK deprecates it for OpenAI, but most other APIs need it.
        builder.putAdditionalBodyProperty("max_tokens", JsonValue.from(properties.maxTokens()));
      }
    }
    if (reasoningModels.contains(request.model())) {
      builder.reasoningEffort(
          ReasoningEffort.of(preset.effortFor(properties.reasoningEffort().name())));
    }
    toolMapper.toTools(request.tools()).forEach(builder::addTool);
    return builder.build();
  }

  private TurnStatus endStatus(TurnAccumulator accumulator, String model) {
    String finishReason = accumulator.finishReason();
    if (finishReason == null) {
      if (!accumulator.hasReceivedChunks()) {
        throw new LlmResponseException(provider, ProviderKind.OPENAI_COMPATIBLE,
            "stream of provider " + provider + " for model " + model
                + " ended without an answer");
      }
      log.error("Stream of provider {} for model {} ended without a finish reason", provider,
          model);
      return TurnStatus.INTERRUPTED;
    }
    if (CONTENT_FILTER.equals(finishReason) || accumulator.isRefusal()) {
      throw new LlmResponseException(provider, ProviderKind.OPENAI_COMPATIBLE,
          refusalMessage(finishReason, accumulator.refusal()));
    }
    if (LENGTH.equals(finishReason)) {
      log.warn("Answer of model {} of provider {} was cut short by the output limit", model,
          provider);
      return TurnStatus.INTERRUPTED;
    }
    return TurnStatus.COMPLETED;
  }

  private String refusalMessage(String finishReason, String refusal) {
    StringBuilder message = new StringBuilder("provider ").append(provider)
        .append(" declined the request");
    if (CONTENT_FILTER.equals(finishReason)) {
      message.append(" (content filter)");
    }
    if (!refusal.isBlank()) {
      message.append(": ").append(refusal.strip());
    }
    return message.toString();
  }

  private static final class ActiveTurn {

    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final CompletableFuture<Optional<Throwable>> end = new CompletableFuture<>();
    private final AtomicReference<@Nullable AsyncStreamResponse<ChatCompletionChunk>> response =
        new AtomicReference<>();

    private AtomicBoolean cancelled() {
      return cancelled;
    }

    private void attach(AsyncStreamResponse<ChatCompletionChunk> stream) {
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
      AsyncStreamResponse<ChatCompletionChunk> stream = response.get();
      if (stream != null) {
        stream.close();
      }
    }
  }

  private final class TurnAccumulator {

    private final Consumer<ChatChunk> chunkConsumer;
    private final boolean showThinking;
    private final ToolCallCollector toolCalls;
    private final StringBuilder content = new StringBuilder();
    private final StringBuilder reasoning = new StringBuilder();
    private final StringBuilder refusal = new StringBuilder();
    private @Nullable CompletionUsage usage;
    private @Nullable String finishReason;
    private boolean receivedChunks;
    private boolean sealed;

    private TurnAccumulator(
        Consumer<ChatChunk> chunkConsumer, boolean showThinking, ToolCallCollector toolCalls) {
      this.chunkConsumer = chunkConsumer;
      this.showThinking = showThinking;
      this.toolCalls = toolCalls;
    }

    /** Called on a thread of the SDK; chunks after the turn has ended are dropped. */
    private synchronized void accept(ChatCompletionChunk chunk) {
      if (sealed) {
        return;
      }
      chunk.usage().ifPresent(reported -> usage = reported);
      // Only one answer is requested: the choice with index 0.
      chunk.choices().orElse(List.of()).stream()
          .filter(choice -> choice.index().orElse(0L) == 0L)
          .forEach(this::acceptChoice);
    }

    private void acceptChoice(ChatCompletionChunk.Choice choice) {
      choice.delta().ifPresent(this::acceptDelta);
      choice.finishReason().ifPresent(reason -> finishReason = reason.asString());
    }

    private void acceptDelta(ChatCompletionChunk.Choice.Delta delta) {
      reasoning(delta).ifPresent(this::acceptReasoning);
      JsonField<String> content = delta._content();
      content.asKnown().ifPresent(this::acceptContent);
      content.asArray().ifPresent(this::acceptContentParts);
      delta.refusal().filter(text -> !text.isEmpty()).ifPresent(text -> {
        receivedChunks = true;
        refusal.append(text);
      });
      List<ChatCompletionChunk.Choice.Delta.ToolCall> calls = delta.toolCalls().orElse(List.of());
      for (int position = 0; position < calls.size(); position++) {
        ChatCompletionChunk.Choice.Delta.ToolCall call = calls.get(position);
        receivedChunks = true;
        Optional<ChatCompletionChunk.Choice.Delta.ToolCall.Function> function = call.function();
        toolCalls.append(call.index().orElse((long) position),
            call.id().orElse(null),
            function.flatMap(ChatCompletionChunk.Choice.Delta.ToolCall.Function::name)
                .orElse(null),
            function.flatMap(ChatCompletionChunk.Choice.Delta.ToolCall.Function::arguments)
                .orElse(null));
      }
    }

    private void acceptReasoning(String text) {
      if (text.isEmpty()) {
        return;
      }
      receivedChunks = true;
      reasoning.append(text);
      if (showThinking) {
        chunkConsumer.accept(new ChatChunk.Thinking(text));
      }
    }

    private void acceptContent(String text) {
      if (text.isEmpty()) {
        return;
      }
      receivedChunks = true;
      content.append(text);
      chunkConsumer.accept(new ChatChunk.Content(text));
    }

    /**
     * Content as a list of parts, as Mistral sends it for a reasoning model: {@code text} parts
     * are the answer, {@code thinking} parts the reasoning, as a text or a list of text parts.
     */
    private void acceptContentParts(List<JsonValue> parts) {
      for (JsonValue part : parts) {
        if (!(part instanceof JsonObject object)) {
          continue;
        }
        Map<String, JsonValue> fields = object.values();
        String type = fields.get("type") instanceof JsonString value ? value.value() : "";
        if ("text".equals(type)) {
          acceptContent(text(fields.get("text")));
        } else if ("thinking".equals(type)) {
          acceptReasoning(text(fields.get("thinking")));
        }
      }
    }

    private static String text(@Nullable JsonValue value) {
      if (value instanceof JsonString text) {
        return text.value();
      }
      StringBuilder joined = new StringBuilder();
      if (value instanceof JsonArray parts) {
        for (JsonValue part : parts.values()) {
          if (part instanceof JsonObject object
              && object.values().get("text") instanceof JsonString text) {
            joined.append(text.value());
          }
        }
      }
      return joined.toString();
    }

    private Optional<String> reasoning(ChatCompletionChunk.Choice.Delta delta) {
      for (String field : REASONING_FIELDS) {
        if (delta._allProperties().get(field) instanceof JsonString text
            && !text.value().isEmpty()) {
          return Optional.of(text.value());
        }
      }
      return Optional.empty();
    }

    private synchronized void seal() {
      sealed = true;
    }

    private synchronized boolean hasReceivedChunks() {
      return receivedChunks;
    }

    private synchronized @Nullable String finishReason() {
      return finishReason;
    }

    private synchronized String refusal() {
      return refusal.toString();
    }

    /** A refusal is an answer that has nothing but the refusal text. */
    private synchronized boolean isRefusal() {
      return !refusal.isEmpty() && content.isEmpty() && !toolCalls.hasCalls();
    }

    private synchronized ChatCompletion complete(TurnStatus status, long startedAt) {
      CompletionUsage reported = usage;
      TokenUsage tokens = reported == null ? TokenUsage.EMPTY : usageMapper.toTokenUsage(reported);
      Duration elapsed = Duration.ofNanos(System.nanoTime() - startedAt);
      ProviderState state = preset.replaysReasoning() && !reasoning.isEmpty()
          ? new ProviderState(provider, reasoning.toString())
          : null;
      if (status != TurnStatus.COMPLETED || !toolCalls.hasCalls()) {
        return new ChatCompletion(content.toString(), status, tokens, elapsed, List.of(), null,
            state);
      }
      CollectedToolCalls collected = toolCalls.finish();
      return new ChatCompletion(content.toString(), status, tokens, elapsed, collected.calls(),
          collected.error(), state);
    }
  }
}
