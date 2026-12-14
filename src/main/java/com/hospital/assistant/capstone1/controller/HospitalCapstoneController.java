package com.hospital.assistant.capstone1.controller;

import com.hospital.assistant.capstone1.dto.CapstoneChatResponse;
import com.hospital.assistant.capstone1.service.HospitalCapstoneService;
import com.hospital.assistant.capstone1.tools.HospitalCapstoneTools;
import com.hospital.assistant.capstone1.tools.HospitalCapstoneTools.ApprovalTicket;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@CrossOrigin(origins = "*")
@RestController
@RequestMapping("/api/v8/capstone")
public class HospitalCapstoneController {

    private final HospitalCapstoneService capstoneService;
    private final HospitalCapstoneTools capstoneTools;

    // Lightweight inline record for supervisor approval/rejection JSON body
    public record ApprovalDecision(boolean approved, String reviewerName, String reviewerNotes) {}

    public HospitalCapstoneController(
            HospitalCapstoneService capstoneService,
            HospitalCapstoneTools capstoneTools
    ) {
        this.capstoneService = capstoneService;
        this.capstoneTools = capstoneTools;
    }

    /**
     * 1. Hybrid PDF + RapidOCR Ingestion into PostgreSQL pgvector (port 5434)
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String,Object>> uploadDocument(
            @RequestParam("file") MultipartFile file
    ) throws IOException {
        return ResponseEntity.ok(capstoneService.ingestPdf(file));
    }

    /**
     * 2. Unified Conversational API (Guardrails + Memory + pgvector RAG + Live Tools + HITL)
     */
    @GetMapping("/chat")
    public ResponseEntity<CapstoneChatResponse> chat(
            @RequestParam(value = "conversationId", defaultValue = "capstone-801") String conversationId,
            @RequestParam("message") String message,
            @RequestParam(value = "fileName", required = false) String fileName
    ) {
        if (message == null || message.isBlank()) {
            return ResponseEntity.badRequest().build();
        }

        String reply = capstoneService.askUnifiedAssistant(conversationId, message, fileName);

        String documentScope = (fileName != null && !fileName.isBlank())
                ? "Filtered PDF: " + fileName
                : "All Stored pgvector Documents";

        return ResponseEntity.ok(new CapstoneChatResponse(
                conversationId,
                documentScope,
                message,
                reply,
                Instant.now()
        ));
    }

    /**
     * 3. Supervisor Queue: View all pending Human-in-the-Loop approval tickets
     */
    @GetMapping("/approvals")
    public ResponseEntity<List<ApprovalTicket>> listPendingApprovals() {
        return ResponseEntity.ok(capstoneTools.getPendingApprovals());
    }

    /**
     * 4. Supervisor Decision: Approve (true) or Reject (false) a queued high-risk action
     */
    @PostMapping("/approvals/{approvalId}/decide")
    public ResponseEntity<ApprovalTicket> decideApproval(
            @PathVariable("approvalId") String approvalId,
            @RequestBody ApprovalDecision decision
    ) {
        ApprovalTicket result = capstoneTools.decideApproval(
                approvalId,
                decision.approved(),
                decision.reviewerName(),
                decision.reviewerNotes()
        );
        return ResponseEntity.ok(result);
    }

    /**
     * List all uploaded PDF / Prescription files stored in pgvector
     */
    @GetMapping("/documents")
    public ResponseEntity<List<String>> listUploadedDocuments() {
        return ResponseEntity.ok(capstoneService.listUploadedDocuments());
    }

    @DeleteMapping("/documents")
    public ResponseEntity<Map<String,Object>> deleteUploadedDocument(
            @RequestParam("fileName") String fileName
    ) {
        int deletedChunks = capstoneService.deleteDocument(fileName);
        return ResponseEntity.ok(Map.of(
                "fileName", fileName,
                "deletedChunks", deletedChunks,
                "status", deletedChunks > 0 ? "DELETED" : "NOT_FOUND"
        ));
    }

}