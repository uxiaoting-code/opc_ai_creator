package com.opc.server.repository;

import com.opc.server.entity.AiCreationWorkflowStep;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AiCreationWorkflowStepRepository extends JpaRepository<AiCreationWorkflowStep, Long> {

    List<AiCreationWorkflowStep> findByWorkflowIdOrderByStepNoAsc(Long workflowId);
}