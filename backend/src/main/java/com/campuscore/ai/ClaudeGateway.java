package com.campuscore.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.MessageCreateParams;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Thin wrapper around the Anthropic Java SDK. Credentials come from the environment
 * (ANTHROPIC_API_KEY, or a profile from `ant auth login`).
 */
@Component
public class ClaudeGateway {
    private static final Logger log = LoggerFactory.getLogger(ClaudeGateway.class);

    public record Turn(String role, String content) {}

    private final boolean enabled;
    private final String model;
    private final long maxTokens;
    private volatile AnthropicClient client;

    public ClaudeGateway(@Value("${campuscore.ai.enabled}") boolean enabled,
                         @Value("${campuscore.ai.model}") String model,
                         @Value("${campuscore.ai.max-tokens}") long maxTokens) {
        this.enabled = enabled;
        this.model = model;
        this.maxTokens = maxTokens;
    }

    public boolean isEnabled() { return enabled; }
    public String model() { return model; }

    /**
     * Sends the conversation and returns Claude's text, or empty if the model declined.
     * Throws on transport/auth errors so the caller can fall back (AI-03).
     */
    public Optional<String> complete(String system, List<Turn> conversation) {
        MessageCreateParams.Builder params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(maxTokens)
                .system(system)
                // Chat replies are short; low effort keeps them fast. Raise for heavier planning.
                .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.LOW).build())
                // If a safety classifier declines, let the API retry on a fallback model server-side.
                .fallbacksDefault()
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01);
        for (Turn t : conversation) {
            if (t.role().equals("assistant")) params.addAssistantMessage(t.content());
            else params.addUserMessage(t.content());
        }
        BetaMessage response = client().beta().messages().create(params.build());
        if (response.stopReason().map(r -> r.equals(BetaStopReason.REFUSAL)).orElse(false)) {
            log.info("Claude declined an assistant request");
            return Optional.empty();
        }
        String text = response.content().stream()
                .flatMap(b -> b.text().stream())
                .map(t -> t.text())
                .collect(Collectors.joining("\n"))
                .trim();
        return text.isEmpty() ? Optional.empty() : Optional.of(text);
    }

    /** Runs one tool call for the conversation loop. */
    public interface ToolRunner {
        AiTools.Outcome run(String name, java.util.Map<?, ?> input);
    }

    /**
     * AI-05/06: a manual tool-use loop with streaming. Text is passed to onText as it arrives; every tool call is
     * executed by the caller-supplied runner (which only reads data, or records a suggestion for the user).
     * Returns the final text, or empty if the model declined.
     */
    public Optional<String> converse(String system, List<Turn> conversation, List<com.anthropic.models.beta.messages.BetaTool> tools,
                                     ToolRunner runner, java.util.function.Consumer<String> onText) {
        MessageCreateParams.Builder params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(maxTokens)
                .system(system)
                .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.LOW).build())
                .fallbacksDefault()
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01);
        tools.forEach(params::addTool);
        for (Turn t : conversation) {
            if (t.role().equals("assistant")) params.addAssistantMessage(t.content());
            else params.addUserMessage(t.content());
        }
        StringBuilder all = new StringBuilder();
        for (int round = 0; round < 6; round++) {
            com.anthropic.helpers.BetaMessageAccumulator acc = com.anthropic.helpers.BetaMessageAccumulator.create();
            try (com.anthropic.core.http.StreamResponse<com.anthropic.models.beta.messages.BetaRawMessageStreamEvent> stream =
                         client().beta().messages().createStreaming(params.build())) {
                stream.stream()
                        .peek(acc::accumulate)
                        .flatMap(e -> e.contentBlockDelta().stream())
                        .flatMap(d -> d.delta().text().stream())
                        .forEach(d -> {
                            all.append(d.text());
                            onText.accept(d.text());
                        });
            }
            BetaMessage message = acc.message();
            BetaStopReason stop = message.stopReason().orElse(null);
            if (BetaStopReason.REFUSAL.equals(stop)) {
                log.info("Claude declined an assistant request");
                return Optional.empty();
            }
            if (BetaStopReason.PAUSE_TURN.equals(stop)) {        // server paused a long turn: send it back to continue
                params.addMessage(message);
                continue;
            }
            if (!BetaStopReason.TOOL_USE.equals(stop)) break;
            List<com.anthropic.models.beta.messages.BetaContentBlockParam> results = new java.util.ArrayList<>();
            for (var block : message.content()) {
                block.toolUse().ifPresent(use -> {
                    java.util.Map<?, ?> input;
                    try {
                        input = use._input().convert(java.util.Map.class);
                    } catch (RuntimeException e) {
                        input = null;
                    }
                    AiTools.Outcome out = input == null ? new AiTools.Outcome("Tool input was not valid JSON", true, List.of())
                            : runner.run(use.name(), input);
                    results.add(com.anthropic.models.beta.messages.BetaContentBlockParam.ofToolResult(
                            com.anthropic.models.beta.messages.BetaToolResultBlockParam.builder()
                                    .toolUseId(use.id()).content(out.text()).isError(out.error()).build()));
                });
            }
            params.addMessage(message);
            params.addUserMessageOfContentBlockParams(results);
            if (all.length() > 0 && !all.toString().endsWith("\n")) {
                all.append("\n\n");
                onText.accept("\n\n");
            }
        }
        String text = all.toString().trim();
        return text.isEmpty() ? Optional.empty() : Optional.of(text);
    }

    private AnthropicClient client() {
        AnthropicClient c = client;
        if (c == null) {
            synchronized (this) {
                if (client == null) client = AnthropicOkHttpClient.fromEnv();
                c = client;
            }
        }
        return c;
    }
}
