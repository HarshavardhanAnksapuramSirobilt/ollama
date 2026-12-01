# MCP (Day 9): Model Context Protocol Client Integration

## What Was Built (`com.hospital.assistant.mcp`)
* **Pre-Built STDIO MCP Servers (`application.yml`):**
    * `hospital-files` (`@modelcontextprotocol/server-filesystem`): Sandboxed file operations (`list_directory`, `read_file`, `write_file`, `search_files`) scoped to `C:/hospital-mcp-reports`.
    * `hospital-db` (`@modelcontextprotocol/server-postgres`): Read-only SQL `query` inspection against PostgreSQL `hospital_db` on port `5434`.
* **`McpHospitalService9.java` (`mcp.service`):** Injects Spring AI's auto-configured `ToolCallbackProvider` (`SyncMcpToolCallbackProvider`) into a dedicated `ChatClient` via `.defaultTools(mcpToolCallbackProvider)` (`temperature = 0.0`).
* **`McpHospitalController9.java` (`mcp.controller`):** Exposes `GET /api/v9/mcp/tools` (dynamic MCP tool discovery) and `GET /api/v9/mcp/chat` (MCP tool execution).

## Verified Endpoints
* `GET http://localhost:8080/api/v9/mcp/tools` — Lists all external tools dynamically discovered from connected MCP servers at startup.
* `GET http://localhost:8080/api/v9/mcp/chat?message=List all files in C:/hospital-mcp-reports and read discharge_summary_harsha.txt`
* `GET http://localhost:8080/api/v9/mcp/chat?message=Create a new file C:/hospital-mcp-reports/lab_alert_ananya.txt noting that Dr. Ananya Sharma reviewed ECG results at 11:30 AM.`
* `GET http://localhost:8080/api/v9/mcp/chat?message=Query the PostgreSQL database to count how many rows are in vector_store`