package com.hospital.assistant.hitl.dto;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

public class TriageModels {

    public record PatientVitals(
            String bp,
            Integer spo2,
            Integer heartRate,
            Double tempC
    ) {}

    public record SuggestedMedicine(
            @JsonPropertyDescription("Short identifier such as M1, M2, M3")
            String medId,

            @JsonPropertyDescription("Generic or standard medicine name and strength, e.g., Paracetamol 650mg")
            String name,

            @JsonPropertyDescription("Dosage and duration instruction, e.g., 1 tablet every 8 hours for 3 days")
            String dosage,

            @JsonPropertyDescription("Brief clinical reason for suggesting this medicine")
            String reason
    ) {}

    public record AiClinicalPrediction(
            @JsonPropertyDescription("Triage priority level: HIGH, MEDIUM, or LOW")
            String priority,

            @JsonPropertyDescription("Primary suspected clinical diagnosis")
            String predictedDiagnosis,

            @JsonPropertyDescription("Recommended hospital department, e.g., Cardiology, Pulmonology, General Medicine")
            String recommendedDepartment,

            @JsonPropertyDescription("Concise clinical reasoning linking the patient's vitals and symptoms to the diagnosis")
            String clinicalReasoning,

            @JsonPropertyDescription("List of 2 to 4 initial supportive or first-line medicines for nurse verification")
            List<SuggestedMedicine> suggestedMedicines
    ) {}

    public record TriageIntakeRequest(
            String patientName,
            Integer age,
            PatientVitals vitals,
            List<String> symptoms
    ) {}

    public record NurseReviewDecisionRequest(
            /**
             * APPROVED | PARTIALLY_APPROVED | REJECTED
             */
            String decision,
            String finalPriority,
            List<SuggestedMedicine> approvedMedicines,
            String reviewedBy,
            String nurseNotes
    ) {}
}