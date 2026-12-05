package com.quantedge.backend.service.agent.specialist;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import com.quantedge.backend.config.ReasoningContentSupport;
import com.quantedge.backend.service.agent.AgentRunContext;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeTypeUtils;

/**
 * Makes one tool-less model call on behalf of a specialist and parses its answer into a typed
 * record. Every call spends the task's Groq budget. A reply that isn't valid JSON for the schema
 * gets exactly one corrective retry. Specialists never get tools here, which is the point: text
 * read from an image or document cannot make a perception specialist act.
 */
@Component
public class SpecialistRunner {

    /** Low temperature: specialists transcribe and extract, they don't brainstorm. */
    private static final double TEMPERATURE = 0.1;

    private static final Pattern THINK_BLOCK = Pattern.compile("(?s)<think>.*?</think>");

    private final ChatModel chatModel;
    private final Integer maxTokens;

    public SpecialistRunner(ChatModel chatModel, @Value("${quantedge.ai.groq.max-tokens}") Integer maxTokens) {
        this.chatModel = chatModel;
        this.maxTokens = maxTokens;
    }

    /** Calls {@code model} with optional PNG images and returns the reply parsed as {@code type}. */
    public <T> T runStructured(
            AgentRunContext ctx,
            String model,
            String systemPrompt,
            String userText,
            List<byte[]> pngImages,
            Class<T> type) {
        BeanOutputConverter<T> converter = new BeanOutputConverter<>(type);
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(systemPrompt + "\n\n" + converter.getFormat()));
        messages.add(userMessage(userText, pngImages));

        String reply = call(ctx, model, messages);
        try {
            return converter.convert(extractJson(reply));
        } catch (RuntimeException firstFailure) {
            messages.add(new AssistantMessage(reply));
            messages.add(new UserMessage("That reply was not valid JSON for the required schema. Respond again with"
                    + " only the JSON object - no prose, no code fences."));
            String retry = call(ctx, model, messages);
            try {
                return converter.convert(extractJson(retry));
            } catch (RuntimeException secondFailure) {
                throw new SpecialistOutputException("The specialist did not return valid structured output.");
            }
        }
    }

    /** Calls {@code model} with optional PNG images and returns its plain-text reply. */
    public String runText(
            AgentRunContext ctx, String model, String systemPrompt, String userText, List<byte[]> pngImages) {
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(systemPrompt));
        messages.add(userMessage(userText, pngImages));
        return call(ctx, model, messages);
    }

    private String call(AgentRunContext ctx, String model, List<Message> messages) {
        ctx.consumeLlmCall(false);
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(model)
                .temperature(TEMPERATURE)
                .maxTokens(maxTokens)
                .build();
        ChatResponse response = chatModel.call(new Prompt(ReasoningContentSupport.strip(messages), options));
        String text = response == null || response.getResult() == null
                ? null
                : response.getResult().getOutput().getText();
        return text == null ? "" : THINK_BLOCK.matcher(text).replaceAll("").strip();
    }

    private static UserMessage userMessage(String text, List<byte[]> pngImages) {
        if (pngImages == null || pngImages.isEmpty()) {
            return new UserMessage(text);
        }
        List<Media> media = pngImages.stream()
                .map(bytes -> new Media(MimeTypeUtils.IMAGE_PNG, new ByteArrayResource(bytes)))
                .toList();
        return UserMessage.builder().text(text).media(media).build();
    }

    /** The outermost JSON object in a reply, tolerating code fences or a sentence around it. */
    static String extractJson(String reply) {
        if (reply == null) {
            return "";
        }
        int start = reply.indexOf('{');
        int end = reply.lastIndexOf('}');
        return start >= 0 && end > start ? reply.substring(start, end + 1) : reply;
    }

    /** A specialist's reply could not be parsed even after one corrective retry. */
    public static class SpecialistOutputException extends RuntimeException {
        public SpecialistOutputException(String message) {
            super(message);
        }
    }
}
