package com.hospital.assistant.mcp.service;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class McpHospitalService9 {

    private final ChatClient mcpChatClient;
    private final ToolCallbackProvider mcpToolCallbackProvider;

    public McpHospitalService9(
            ChatClient.Builder chatClientBuilder,
            ToolCallbackProvider mcpToolCallbackProvider
    ) {
        this.mcpToolCallbackProvider = mcpToolCallbackProvider;

        // Build an isolated ChatClient wired with external pre-built MCP servers
        this.mcpChatClient = chatClientBuilder.clone()
                .defaultSystem(
                        "You are an MCP-Enabled Hospital Data & Reports Assistant. " +
                                "You have access to external tools provided by Model Context Protocol (MCP) servers:\n" +
                                "1. Filesystem MCP Tools (scoped strictly to C:/hospital-mcp-reports): Use these to list, read, " +
                                "search, or write hospital discharge notes and report files.\n" +
                                "2. PostgreSQL MCP Tools (connected to hospital_db): Use the read-only SQL query tool to inspect " +
                                "database tables (such as vector_store) and count or examine stored records.\n\n" +
                                "STRICT RULES:\n" +
                                "- Always use the discovered MCP tools to inspect real files or database tables rather than guessing.\n" +
                                "- When querying PostgreSQL, run valid read-only SELECT queries only.\n" +
                                "- Never diagnose medical conditions or prescribe medications."
                )
                .defaultAdvisors(new SimpleLoggerAdvisor())
                .defaultTools(mcpToolCallbackProvider)
                .defaultOptions(ChatOptions.builder()
                        .temperature(0.0))
                .build();
    }

    /**
     * Lists every external tool dynamically discovered from configured MCP servers at startup.
     */
    public List<Map<String,String>> getDiscoveredMcpTools() {
        ToolCallback[] callbacks = mcpToolCallbackProvider.getToolCallbacks();
        return Arrays.stream(callbacks)
                .map(cb -> {
                    Map<String, String> info = new LinkedHashMap<>();
                    info.put("toolName", cb.getToolDefinition().name());
                    info.put("description", cb.getToolDefinition().description());
                    return info;
                })
                .toList();
    }

    /**
     * Sends a natural-language prompt to the MCP-connected ChatClient.
     */
    public String askMcpAssistant(String message) {
        return this.mcpChatClient.prompt()
                .user(message)
                .call()
                .content();
    }
}