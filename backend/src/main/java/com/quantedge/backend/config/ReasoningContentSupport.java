package com.quantedge.backend.config;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;

/**
 * Groq's reasoning models (e.g. openai/gpt-oss-120b) return a "reasoning_content" field on
 * assistant messages. Spring AI's OpenAiChatModel stashes it into {@link AssistantMessage}
 * metadata under "reasoningContent" and echoes it straight back as an outgoing
 * "reasoning_content" property if that same message is replayed on a later request - which Groq's
 * API rejects with a 400 since that property is output-only. Strip it before any assistant
 * message (whether returned by the model or hand-built, e.g. a synthesized plan turn) goes back
 * out on a subsequent call.
 *
 * <p>Shared by {@link ReasoningContentStrippingAdvisor} (for {@code ChatClient}-based calls, which
 * run this automatically via the advisor chain) and any caller driving {@code ChatModel} directly
 * (which must call {@link #strip(List)} itself before each {@code chatModel.call(...)}).
 */
public final class ReasoningContentSupport {

    private ReasoningContentSupport() {}

    public static List<Message> strip(List<Message> messages) {
        return messages.stream().map(ReasoningContentSupport::stripIfNeeded).toList();
    }

    /**
     * The same conversation with every tool call and tool result rewritten as plain text, for a
     * call made without tools. Groq rejects such a call with "Tool choice is none, but model called
     * a tool" when the model, seeing tool calls in the history, emits another one. With the history
     * flattened the model has nothing to continue but prose, and what the tools returned is kept.
     * Reasoning content is stripped as in {@link #strip(List)}.
     */
    public static List<Message> withoutToolCalls(List<Message> messages) {
        return strip(messages).stream()
                .map(ReasoningContentSupport::flattenToolCalls)
                .toList();
    }

    private static Message flattenToolCalls(Message message) {
        if (message instanceof ToolResponseMessage toolResponses) {
            String results = toolResponses.getResponses().stream()
                    .map(r -> "Result of " + r.name() + ":\n" + r.responseData())
                    .collect(Collectors.joining("\n\n"));
            return new UserMessage(results);
        }
        if (message instanceof AssistantMessage assistant && assistant.hasToolCalls()) {
            String calls = assistant.getToolCalls().stream()
                    .map(c -> "[called " + c.name() + " with " + c.arguments() + "]")
                    .collect(Collectors.joining("\n"));
            String text = assistant.getText();
            return new AssistantMessage(text == null || text.isBlank() ? calls : text + "\n" + calls);
        }
        return message;
    }

    private static Message stripIfNeeded(Message message) {
        if (!(message instanceof AssistantMessage assistantMessage)
                || !assistantMessage.getMetadata().containsKey("reasoningContent")) {
            return message;
        }
        Map<String, Object> metadata = new HashMap<>(assistantMessage.getMetadata());
        metadata.remove("reasoningContent");
        return AssistantMessage.builder()
                .content(assistantMessage.getText())
                .properties(metadata)
                .toolCalls(assistantMessage.getToolCalls())
                .media(assistantMessage.getMedia())
                .build();
    }
}
