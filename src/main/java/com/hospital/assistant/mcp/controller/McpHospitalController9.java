
package com.hospital.assistant.mcp.controller;

import com.hospital.assistant.mcp.service.McpHospitalService9;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v9/mcp")
public class McpHospitalController9 {

    private final McpHospitalService9 mcpHospitalService9;

    public McpHospitalController9(McpHospitalService9 mcpHospitalService9) {
        this.mcpHospitalService9 = mcpHospitalService9;
    }

    /**
     * 1. Inspect all external tools dynamically discovered from MCP servers
     */
    @GetMapping("/tools")
    public ResponseEntity<Map<String, Object>> listDiscoveredTools() {

        List<Map<String, String>> tools =
                mcpHospitalService9.getDiscoveredMcpTools();

        Map<String, Object> response = new LinkedHashMap<>();

        response.put("discoveredToolCount", tools.size());
        response.put("tools", tools);
        response.put("timestamp", Instant.now().toString());

        return ResponseEntity.ok(response);
    }

    /**
     * 2. Chat with the MCP-connected Hospital Assistant
     */
    @GetMapping("/chat")
    public ResponseEntity<Map<String, String>> chatWithMcp(
            @RequestParam("message") String message) {

        if (message == null || message.isBlank()) {
            return ResponseEntity.badRequest().build();
        }

        String reply = mcpHospitalService9.askMcpAssistant(message);

        Map<String, String> response = new LinkedHashMap<>();

        response.put("message", message);
        response.put("reply", reply);
        response.put("timestamp", Instant.now().toString());

        return ResponseEntity.ok(response);
    }
}
