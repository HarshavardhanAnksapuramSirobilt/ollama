package com.hospital.assistant.hitl.service;

import com.hospital.assistant.capstone1.advisor.CapstoneGuardrailAdvisor;
import com.hospital.assistant.hitl.dto.TriageModels.AiClinicalPrediction;
import com.hospital.assistant.hitl.dto.TriageModels.NurseReviewDecisionRequest;
import com.hospital.assistant.hitl.dto.TriageModels.SuggestedMedicine;
import com.hospital.assistant.hitl.dto.TriageModels.TriageIntakeRequest;
import com.hospital.assistant.hitl.entity.ClinicalTriageProposalEntity;
import com.hospital.assistant.hitl.repository.ClinicalTriageProposalRepository;
import jakarta.annotation.PostConstruct;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.core.Ordered;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class ClinicalTriageHitlService {

    private final ChatClient clinicalPredictionClient;
    private final ClinicalTriageProposalRepository repository;
    private final JdbcTemplate jdbcTemplate;

    public ClinicalTriageHitlService(
            ChatClient.Builder chatClientBuilder,
            ClinicalTriageProposalRepository repository,
            JdbcTemplate jdbcTemplate
    ) {
        this.repository = repository;
        this.jdbcTemplate = jdbcTemplate;

        this.clinicalPredictionClient = chatClientBuilder.clone()
                .defaultSystem(
                        "You are a Clinical Triage Decision-Support Assistant generating provisional recommendations " +
                                "for a licensed hospital nurse to review before any action is taken.\n\n" +
                                "STRICT RULES:\n" +
                                "1. Analyze the provided patient age, vital signs (BP, SpO2, Heart Rate, Temperature), and symptoms.\n" +
                                "2. Assign priority strictly as HIGH, MEDIUM, or LOW:\n" +
                                "   - HIGH: SpO2 < 94%, severe chest pain, breathing distress, HR > 120 or < 50, BP > 160/100 or < 90/60, or Temp >= 39.5°C.\n" +
                                "   - MEDIUM: Persistent fever (38.0–39.4°C), moderate pain, infection signs, or stable abnormal vitals.\n" +
                                "   - LOW: Mild symptoms with normal vital signs.\n" +
                                "3. Provide a clear suspected primary diagnosis, recommended department, and concise clinical reasoning.\n" +
                                "4. Suggest 2 to 4 standard initial supportive/first-line medicines (with medId M1, M2..., name, dosage, and reason) " +
                                "strictly as a provisional proposal for nurse verification."
                )
                .defaultAdvisors(
                        new CapstoneGuardrailAdvisor(),
                        SimpleLoggerAdvisor.builder().order(Ordered.HIGHEST_PRECEDENCE + 10).build()
                )
                .defaultOptions(ChatOptions.builder()
                        .temperature(0.0))
                .build();
    }

    /**
     * Ensures the PostgreSQL / Neon table exists automatically on startup.
     */
    @PostConstruct
    public void ensureTriageTableExists() {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS clinical_triage_proposals (
                    triage_id VARCHAR(20) PRIMARY KEY,
                    patient_name VARCHAR(100) NOT NULL,
                    age INTEGER,
                    vitals JSONB,
                    symptoms JSONB,
                    ai_priority VARCHAR(20) NOT NULL,
                    ai_predicted_diagnosis VARCHAR(255) NOT NULL,
                    recommended_department VARCHAR(80),
                    ai_clinical_reasoning TEXT,
                    ai_suggested_medicines JSONB,
                    nurse_decision VARCHAR(25) NOT NULL,
                    final_priority VARCHAR(20),
                    approved_medicines JSONB,
                    reviewed_by VARCHAR(100),
                    nurse_notes TEXT,
                    created_at TIMESTAMPTZ NOT NULL,
                    reviewed_at TIMESTAMPTZ
                )
                """);
    }

    /**
     * Step 1 (Intake -> AI Prediction -> Save PENDING_REVIEW in PostgreSQL / Neon)
     */
    @Transactional
    public ClinicalTriageProposalEntity predictAndQueueTriage(TriageIntakeRequest request) {
        if (request == null || request.patientName() == null || request.patientName().isBlank()) {
            throw new IllegalArgumentException("Patient name is required.");
        }
        if (request.symptoms() == null || request.symptoms().isEmpty()) {
            throw new IllegalArgumentException("At least one symptom is required.");
        }

        String formattedIntake = buildIntakePrompt(request);

        AiClinicalPrediction prediction;
        try {
            prediction = this.clinicalPredictionClient.prompt()
                    .user(formattedIntake)
                    .call()
                    .entity(AiClinicalPrediction.class);
        } catch (Exception ex) {
            prediction = buildFallbackPrediction(request);
        }

        String normalizedPriority = normalizePriority(prediction != null ? prediction.priority() : "MEDIUM");
        if (isCriticalVitalsOrSymptoms(request)) {
            normalizedPriority = "HIGH";
        }

        List<SuggestedMedicine> medicines = (prediction != null && prediction.suggestedMedicines() != null)
                ? prediction.suggestedMedicines()
                : List.of();

        ClinicalTriageProposalEntity entity = new ClinicalTriageProposalEntity();
        entity.setTriageId("TRG-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT));
        entity.setPatientName(request.patientName().trim());
        entity.setAge(request.age());
        entity.setVitals(request.vitals());
        entity.setSymptoms(request.symptoms());
        entity.setAiPriority(normalizedPriority);
        entity.setAiPredictedDiagnosis(
                prediction != null && prediction.predictedDiagnosis() != null
                        ? prediction.predictedDiagnosis()
                        : "Clinical Evaluation Required"
        );
        entity.setRecommendedDepartment(
                prediction != null && prediction.recommendedDepartment() != null
                        ? prediction.recommendedDepartment()
                        : "General Medicine"
        );
        entity.setAiClinicalReasoning(
                prediction != null && prediction.clinicalReasoning() != null
                        ? prediction.clinicalReasoning()
                        : "Provisional assessment generated from reported vitals and symptoms."
        );
        entity.setAiSuggestedMedicines(medicines);
        entity.setNurseDecision("PENDING_REVIEW");
        entity.setFinalPriority(normalizedPriority);
        entity.setApprovedMedicines(new ArrayList<>());
        entity.setCreatedAt(Instant.now());

        return repository.save(entity);
    }

    /**
     * Step 2 (Retrieve Queue or History from PostgreSQL / Neon)
     */
    public List<ClinicalTriageProposalEntity> getProposalsByStatus(String filter) {
        if ("PENDING".equalsIgnoreCase(filter)) {
            return repository.findByNurseDecisionOrderByCreatedAtDesc("PENDING_REVIEW");
        }
        if ("HISTORY".equalsIgnoreCase(filter)) {
            return repository.findByNurseDecisionNotOrderByReviewedAtDesc("PENDING_REVIEW");
        }
        return repository.findAllByOrderByCreatedAtDesc();
    }

    /**
     * Step 3 (Nurse HITL Decision: APPROVED | PARTIALLY_APPROVED | REJECTED)
     */
    @Transactional
    public ClinicalTriageProposalEntity recordNurseDecision(String triageId, NurseReviewDecisionRequest decisionReq) {
        ClinicalTriageProposalEntity entity = repository.findById(triageId)
                .orElseThrow(() -> new IllegalArgumentException("Triage record not found: " + triageId));

        String decision = decisionReq.decision() != null
                ? decisionReq.decision().trim().toUpperCase(Locale.ROOT)
                : "";

        if (!List.of("APPROVED", "PARTIALLY_APPROVED", "REJECTED").contains(decision)) {
            throw new IllegalArgumentException("Decision must be APPROVED, PARTIALLY_APPROVED, or REJECTED.");
        }

        String finalPriority = (decisionReq.finalPriority() != null && !decisionReq.finalPriority().isBlank())
                ? normalizePriority(decisionReq.finalPriority())
                : entity.getAiPriority();

        List<SuggestedMedicine> confirmedMeds = switch (decision) {
            case "APPROVED" -> new ArrayList<>(entity.getAiSuggestedMedicines());
            case "PARTIALLY_APPROVED" -> decisionReq.approvedMedicines() != null
                    ? new ArrayList<>(decisionReq.approvedMedicines())
                    : new ArrayList<>();
            case "REJECTED" -> new ArrayList<>();
            default -> new ArrayList<>();
        };

        entity.setNurseDecision(decision);
        entity.setFinalPriority(finalPriority);
        entity.setApprovedMedicines(confirmedMeds);
        entity.setReviewedBy(
                decisionReq.reviewedBy() != null && !decisionReq.reviewedBy().isBlank()
                        ? decisionReq.reviewedBy().trim()
                        : "Duty Nurse"
        );
        entity.setNurseNotes(decisionReq.nurseNotes());
        entity.setReviewedAt(Instant.now());

        return repository.save(entity);
    }

    private AiClinicalPrediction buildFallbackPrediction(TriageIntakeRequest req) {
        boolean highRisk = isCriticalVitalsOrSymptoms(req);
        return new AiClinicalPrediction(
                highRisk ? "HIGH" : "MEDIUM",
                highRisk ? "Acute Cardiopulmonary / Febrile Evaluation Required" : "Acute Symptomatic Presentation",
                highRisk ? "Cardiology / Emergency" : "General Medicine",
                "Provisional assessment generated from vitals (BP: "
                        + (req.vitals() != null ? req.vitals().bp() : "N/A")
                        + ", SpO2: " + (req.vitals() != null ? req.vitals().spo2() : "N/A")
                        + "%) and symptoms: " + String.join(", ", req.symptoms()),
                List.of(
                        new SuggestedMedicine("M1", "Paracetamol 650mg", "1 tablet SOS for fever/pain (max 3/day)", "Antipyretic & analgesic support"),
                        new SuggestedMedicine("M2", "Oral Rehydration / IV Normal Saline", "As clinically indicated", "Hemodynamic & hydration support")
                )
        );
    }

    private String buildIntakePrompt(TriageIntakeRequest req) {
        String vitalsStr = req.vitals() == null ? "Not recorded" : String.format(
                "BP: %s, SpO2: %s%%, Heart Rate: %s bpm, Temp: %s °C",
                req.vitals().bp() != null ? req.vitals().bp() : "N/A",
                req.vitals().spo2() != null ? req.vitals().spo2() : "N/A",
                req.vitals().heartRate() != null ? req.vitals().heartRate() : "N/A",
                req.vitals().tempC() != null ? req.vitals().tempC() : "N/A"
        );

        return "Patient Name: " + req.patientName() + "\n" +
                "Age: " + (req.age() != null ? req.age() : "Unknown") + "\n" +
                "Vital Signs: " + vitalsStr + "\n" +
                "Reported Symptoms: " + String.join(", ", req.symptoms());
    }

    private boolean isCriticalVitalsOrSymptoms(TriageIntakeRequest req) {
        if (req.vitals() != null) {
            if (req.vitals().spo2() != null && req.vitals().spo2() < 94) return true;
            if (req.vitals().heartRate() != null && (req.vitals().heartRate() > 125 || req.vitals().heartRate() < 45)) return true;
            if (req.vitals().tempC() != null && req.vitals().tempC() >= 39.5) return true;
        }
        String joined = String.join(" ", req.symptoms()).toLowerCase(Locale.ROOT);
        return joined.contains("chest pain") || joined.contains("shortness of breath") || joined.contains("difficulty breathing");
    }

    private String normalizePriority(String raw) {
        if (raw == null) return "MEDIUM";
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (upper.contains("HIGH") || upper.contains("EMERG")) return "HIGH";
        if (upper.contains("LOW")) return "LOW";
        return "MEDIUM";
    }
}