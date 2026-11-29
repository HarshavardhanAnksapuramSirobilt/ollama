# ollama
offline model to build AI assistants

**Prerequisites & Local Setup**

**1. System Requirements**

Java: JDK 21 LTS

Build Tool: Maven 3.9+ (or bundled Maven wrapper)

LLM Runtime: Ollama (runs locally on port 11434)

**2. Install & Configure Ollama (Local LLM)**
This project runs completely free and offline using Ollama:

**Download the Installer:**

Visit the official Ollama download page: **https://ollama.com/download**

Download and run the installer for your OS (Windows, macOS, or Linux).

Once installed, Ollama runs silently in the background (check the system tray icon on Windows/macOS) and exposes a local REST API at http://localhost:11434


**Pull the Required Chat Model:**
ollama pull llama3.2:3b

**Test:**
Get: http://localhost:11434/api/tags


Start PostgreSQL + pgvector (Docker on Port 5434)
docker run -d --name hospital-pgvector -e POSTGRES_USER=hospital -e POSTGRES_PASSWORD=hospital -e POSTGRES_DB=hospital_db -p 5434:5432 pgvector/pgvector:pg16


**Project Modules & Documentation Index**
Foundation Modules (Days 1–3)
Day 1 — Vendor-Agnostic ChatClient Setup: Connects Spring Boot + Spring AI 2.0 to local Ollama (llama3.2:3b) via ChatClient and ChatOptions (GET /api/v1/chat).

Day 2 — Stateful Memory & Prompt Templating (HospitalChatMemoryController): Session-isolated multi-turn chat (conversationId) backed by MessageWindowChatMemory and dynamic PromptTemplate rendering (GET /api/v1/chat, GET /api/v1/chat/intake).

Day 3 — Structured Clinical Triage Extraction (TriageService, HospitalTriageController): Maps unstructured patient intake notes into strongly-typed Java 21 record DTOs (TriageAssessment) via BeanOutputConverter (.entity()) (POST /api/v1/triage/analyze).


**Stage-Wise Modules (Each Package Contains Its Own Detailed README.md)**

From Day 4 onward, every stage is isolated in its own package with dedicated documentation and sample API requests/responses:

Day 4 — Guardrails, Jakarta Validation & Prompt Injection Defense
Pre-LLM CallAdvisor firewall (HospitalGuardrailAdvisor4), Jakarta Bean Validation, deterministic clinical safety overrides, and global 400 Bad Request handling (POST /api/v4/triage/analyze).

Day 5 — Hybrid PDF + RapidOCR RAG Pipeline (pgvector)
Hybrid Apache PDFBox + RapidOCR (ONNX_PPOCR_V3) ingestion into PostgreSQL pgvector (port 5434) with metadata-scoped QuestionAnswerAdvisor retrieval (POST /api/v5/policies/upload, GET /api/v5/policies/ask).

Day 6 — Tool / Function Calling (@Tool)
Exposes live doctor schedules, validated provisional appointment booking, and status checks via @Tool and @ToolParam (GET /api/v6/agent/chat).

Day 7 — Human-in-the-Loop (HITL) Approval Gates
Two-stage Draft -> Suspend -> Approve -> Commit workflow queuing high-risk appointment cancellations behind supervisor approval (GET /api/v7/agent/chat, /api/v7/approvals/...).

Capstone 1 — Unified Multi-Capability Hospital AI Assistant
Self-contained production-style assistant combining CapstoneGuardrailAdvisor, SimpleLoggerAdvisor, MessageWindowChatMemory, QuestionAnswerAdvisor (pgvector), live @Tool operations, and HITL supervisor approvals under /api/v8/capstone.