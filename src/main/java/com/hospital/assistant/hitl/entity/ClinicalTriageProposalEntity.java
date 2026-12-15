package com.hospital.assistant.hitl.entity;

import com.hospital.assistant.hitl.dto.TriageModels.PatientVitals;
import com.hospital.assistant.hitl.dto.TriageModels.SuggestedMedicine;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "clinical_triage_proposals")
public class ClinicalTriageProposalEntity {

    @Id
    @Column(name = "triage_id", length = 20, nullable = false)
    private String triageId;

    @Column(name = "patient_name", length = 100, nullable = false)
    private String patientName;

    @Column(name = "age")
    private Integer age;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "vitals", columnDefinition = "jsonb")
    private PatientVitals vitals;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "symptoms", columnDefinition = "jsonb")
    private List<String> symptoms = new ArrayList<>();

    @Column(name = "ai_priority", length = 20, nullable = false)
    private String aiPriority;

    @Column(name = "ai_predicted_diagnosis", length = 255, nullable = false)
    private String aiPredictedDiagnosis;

    @Column(name = "recommended_department", length = 80)
    private String recommendedDepartment;

    @Column(name = "ai_clinical_reasoning", columnDefinition = "TEXT")
    private String aiClinicalReasoning;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "ai_suggested_medicines", columnDefinition = "jsonb")
    private List<SuggestedMedicine> aiSuggestedMedicines = new ArrayList<>();

    /**
     * PENDING_REVIEW | APPROVED | PARTIALLY_APPROVED | REJECTED
     */
    @Column(name = "nurse_decision", length = 25, nullable = false)
    private String nurseDecision;

    @Column(name = "final_priority", length = 20)
    private String finalPriority;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "approved_medicines", columnDefinition = "jsonb")
    private List<SuggestedMedicine> approvedMedicines = new ArrayList<>();

    @Column(name = "reviewed_by", length = 100)
    private String reviewedBy;

    @Column(name = "nurse_notes", columnDefinition = "TEXT")
    private String nurseNotes;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    public ClinicalTriageProposalEntity() {}

    public String getTriageId() { return triageId; }
    public void setTriageId(String triageId) { this.triageId = triageId; }

    public String getPatientName() { return patientName; }
    public void setPatientName(String patientName) { this.patientName = patientName; }

    public Integer getAge() { return age; }
    public void setAge(Integer age) { this.age = age; }

    public PatientVitals getVitals() { return vitals; }
    public void setVitals(PatientVitals vitals) { this.vitals = vitals; }

    public List<String> getSymptoms() { return symptoms; }
    public void setSymptoms(List<String> symptoms) { this.symptoms = symptoms; }

    public String getAiPriority() { return aiPriority; }
    public void setAiPriority(String aiPriority) { this.aiPriority = aiPriority; }

    public String getAiPredictedDiagnosis() { return aiPredictedDiagnosis; }
    public void setAiPredictedDiagnosis(String aiPredictedDiagnosis) { this.aiPredictedDiagnosis = aiPredictedDiagnosis; }

    public String getRecommendedDepartment() { return recommendedDepartment; }
    public void setRecommendedDepartment(String recommendedDepartment) { this.recommendedDepartment = recommendedDepartment; }

    public String getAiClinicalReasoning() { return aiClinicalReasoning; }
    public void setAiClinicalReasoning(String aiClinicalReasoning) { this.aiClinicalReasoning = aiClinicalReasoning; }

    public List<SuggestedMedicine> getAiSuggestedMedicines() { return aiSuggestedMedicines; }
    public void setAiSuggestedMedicines(List<SuggestedMedicine> aiSuggestedMedicines) { this.aiSuggestedMedicines = aiSuggestedMedicines; }

    public String getNurseDecision() { return nurseDecision; }
    public void setNurseDecision(String nurseDecision) { this.nurseDecision = nurseDecision; }

    public String getFinalPriority() { return finalPriority; }
    public void setFinalPriority(String finalPriority) { this.finalPriority = finalPriority; }

    public List<SuggestedMedicine> getApprovedMedicines() { return approvedMedicines; }
    public void setApprovedMedicines(List<SuggestedMedicine> approvedMedicines) { this.approvedMedicines = approvedMedicines; }

    public String getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(String reviewedBy) { this.reviewedBy = reviewedBy; }

    public String getNurseNotes() { return nurseNotes; }
    public void setNurseNotes(String nurseNotes) { this.nurseNotes = nurseNotes; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }
}