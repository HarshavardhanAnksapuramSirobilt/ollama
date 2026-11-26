package com.hospital.assistant.capstone1.dto;

import java.time.Instant;

public record CapstoneChatResponse(
        String conversationId,
        String documentScope,
        String userMessage,
        String reply,
        Instant timestamp
) {}

/*
conversationId: Confirms which MessageWindowChatMemory session bucket handled the request.

documentScope: Shows whether QuestionAnswerAdvisor searched across all stored pgvector documents or filtered to a specific uploaded PDF (source_file == '...').

userMessage & reply: Pairs the exact input prompt with the grounded assistant output for easy audit logging.

Instant timestamp: Records the UTC execution timestamp in ISO-8601 format.
*/