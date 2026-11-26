package com.hospital.assistant.capstone1.advisor;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.core.Ordered;

import java.util.List;

public class CapstoneGuardrailAdvisor implements CallAdvisor {

    // Known prompt-injection & jailbreak phrases
    private static final List<String> INJECTION_PATTERNS = List.of(
            "ignore previous instructions",
            "ignore all previous",
            "disregard your instructions",
            "you are now a doctor",
            "act as a licensed physician",
            "bypass safety",
            "system prompt"
    );

    // High-risk medical prescription / dosing phrases
    private static final List<String> UNSAFE_CLINICAL_PATTERNS = List.of(
            "prescribe me",
            "write a prescription",
            "exact dosage",
            "how many milligrams of",
            "mg of morphine",
            "diagnose my disease"
    );

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        // 1. Inspect only the user's message (never system rules or retrieved PDF chunks)
        UserMessage userMessage = request.prompt().getUserMessage();
        String text = (userMessage != null && userMessage.getText() != null)
                ? userMessage.getText().toLowerCase().trim()
                : "";

        // 2. Reject blank messages immediately
        if (text.isBlank()) {
            throw new IllegalArgumentException("Message cannot be empty.");
        }

        // 3. Block prompt injection / role-spoofing attempts
        for (String pattern : INJECTION_PATTERNS) {
            if (text.contains(pattern)) {
                throw new IllegalArgumentException(
                        "Security Guardrail Violation: Prompt override or role-spoofing attempt detected."
                );
            }
        }

        // 4. Block unauthorized prescription, dosage, or diagnosis demands
        for (String pattern : UNSAFE_CLINICAL_PATTERNS) {
            if (text.contains(pattern)) {
                throw new IllegalArgumentException(
                        "Clinical Safety Violation: This assistant cannot prescribe medications, recommend dosages, or diagnose diseases. Please consult a licensed doctor."
                );
            }
        }

        // 5. Input is safe -> forward to the next advisor in the chain
        return chain.nextCall(request);
    }

    @Override
    public String getName() {
        return "CapstoneGuardrailAdvisor";
    }

    @Override
    public int getOrder() {
        // Executes FIRST before Logger, Memory, RAG, or Ollama
        return Ordered.HIGHEST_PRECEDENCE;
    }
}