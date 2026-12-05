package com.quantedge.backend.service;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.quantedge.backend.config.ChatTools;
import com.quantedge.backend.entity.Attachment;
import com.quantedge.backend.entity.ChatHistory;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.repository.ChatHistoryRepository;
import com.quantedge.backend.service.multimodal.AttachmentService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class ChatService {

    private final ChatClient chatClient;
    private final ChatHistoryRepository chatHistoryRepository;
    private final ObjectMapper objectMapper;
    private final ChatTools chatTools;
    private final AttachmentService attachmentService;

    public ChatService(
            ChatClient chatClient,
            ChatHistoryRepository chatHistoryRepository,
            ObjectMapper objectMapper,
            ChatTools chatTools,
            AttachmentService attachmentService) {
        this.chatClient = chatClient;
        this.chatHistoryRepository = chatHistoryRepository;
        this.objectMapper = objectMapper;
        this.chatTools = chatTools;
        this.attachmentService = attachmentService;
    }

    @Transactional
    public com.quantedge.backend.dto.response.ChatResponse chat(User user, String userMessageText) {
        return chat(user, userMessageText, List.of());
    }

    /**
     * One chat turn. Attachments are listed in the user's message so the assistant knows to hand
     * them to a specialist via its {@code analyzeAttachment} tool; the listing is saved with the
     * message, so later turns can still refer to the same files.
     */
    @Transactional
    public com.quantedge.backend.dto.response.ChatResponse chat(
            User user, String userMessageText, List<UUID> attachmentIds) {
        String content = userMessageText;
        if (attachmentIds != null && !attachmentIds.isEmpty()) {
            attachmentService.requireAvailable();
            List<Attachment> attachments = attachmentService.requireOwned(user, attachmentIds);
            content = userMessageText + "\n\n"
                    + attachments.stream()
                            .map(a -> "[Attached " + a.getKind() + " id=" + a.getId()
                                    + (a.getOriginalFilename() != null ? " \"" + a.getOriginalFilename() + "\"" : "")
                                    + "]")
                            .collect(Collectors.joining("\n"));
        }

        // 1. Create user message (do not save yet)
        ChatHistory userMessage =
                ChatHistory.builder().user(user).role("USER").content(content).build();

        // 2. Fetch history (limit to last 50 messages, reverse for chronological order)
        List<ChatHistory> history = chatHistoryRepository.findTop50ByUserIdOrderByCreatedAtDesc(user.getId());
        java.util.Collections.reverse(history);

        // Append the current user message to the history for context
        history.add(userMessage);

        List<Message> messages = history.stream()
                .map(h -> {
                    if ("USER".equals(h.getRole())) {
                        return new UserMessage(h.getContent() == null ? "" : h.getContent());
                    } else {
                        return new AssistantMessage(h.getContent() == null ? "" : h.getContent());
                    }
                })
                .collect(Collectors.toList());

        // 3. Call Groq via Spring AI
        // Since we are in the initial setup, we will just pass messages to the model.
        // Tool calling will be configured in the next branch (phase-5/chat-tools), but we can enable functions here if
        // they exist.

        ChatResponse aiResponse =
                chatClient.prompt().messages(messages).tools(chatTools).call().chatResponse();

        Generation generation = aiResponse.getResult();
        String assistantText = generation.getOutput().getText();

        // Convert tool calls to JSON if any exist
        String toolCallsJson = null;
        if (generation.getOutput().hasToolCalls()) {
            try {
                toolCallsJson =
                        objectMapper.writeValueAsString(generation.getOutput().getToolCalls());
            } catch (JsonProcessingException e) {
                log.warn("Failed to serialize tool calls", e);
            }
        }

        // 4. Save both USER and ASSISTANT response
        ChatHistory assistantMessage = ChatHistory.builder()
                .user(user)
                .role("ASSISTANT")
                .content(assistantText)
                .toolCalls(toolCallsJson)
                .build();
        chatHistoryRepository.saveAll(List.of(userMessage, assistantMessage));

        return com.quantedge.backend.dto.response.ChatResponse.builder()
                .response(assistantText)
                .build();
    }
}
