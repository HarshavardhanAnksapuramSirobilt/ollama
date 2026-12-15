package com.hospital.assistant.hitl.controller;

import com.hospital.assistant.hitl.dto.TriageModels.NurseReviewDecisionRequest;
import com.hospital.assistant.hitl.dto.TriageModels.TriageIntakeRequest;
import com.hospital.assistant.hitl.entity.ClinicalTriageProposalEntity;
import com.hospital.assistant.hitl.service.ClinicalTriageHitlService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@CrossOrigin(origins = "*")
@RestController
@RequestMapping("/api/hitl/triage")
public class ClinicalTriageHitlController {

    private final ClinicalTriageHitlService triageHitlService;

    public ClinicalTriageHitlController(ClinicalTriageHitlService triageHitlService) {
        this.triageHitlService = triageHitlService;
    }

    /**
     * 1. Intake Vitals & Symptoms -> AI predicts Diagnosis, Priority & Medicines -> Saved to Neon/Postgres
     */
    @PostMapping("/predict")
    public ResponseEntity<ClinicalTriageProposalEntity> predictAndQueue(
            @RequestBody TriageIntakeRequest request
    ) {
        return ResponseEntity.ok(triageHitlService.predictAndQueueTriage(request));
    }

    /**
     * 2. Fetch Queue from Neon/Postgres (?status=PENDING | HISTORY | ALL)
     */
    @GetMapping
    public ResponseEntity<List<ClinicalTriageProposalEntity>> listProposals(
            @RequestParam(value = "status", defaultValue = "ALL") String status
    ) {
        return ResponseEntity.ok(triageHitlService.getProposalsByStatus(status));
    }

    /**
     * 3. Nurse HITL Decision: APPROVED (Take All) | PARTIALLY_APPROVED (Partial Take) | REJECTED
     */
    @PostMapping("/{triageId}/decide")
    public ResponseEntity<ClinicalTriageProposalEntity> decideProposal(
            @PathVariable("triageId") String triageId,
            @RequestBody NurseReviewDecisionRequest decisionRequest
    ) {
        return ResponseEntity.ok(triageHitlService.recordNurseDecision(triageId, decisionRequest));
    }
}