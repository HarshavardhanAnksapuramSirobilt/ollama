package com.hospital.assistant.hitl.repository;

import com.hospital.assistant.hitl.entity.ClinicalTriageProposalEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ClinicalTriageProposalRepository extends JpaRepository<ClinicalTriageProposalEntity, String> {

    List<ClinicalTriageProposalEntity> findByNurseDecisionOrderByCreatedAtDesc(String nurseDecision);

    List<ClinicalTriageProposalEntity> findByNurseDecisionNotOrderByReviewedAtDesc(String nurseDecision);

    List<ClinicalTriageProposalEntity> findAllByOrderByCreatedAtDesc();
}