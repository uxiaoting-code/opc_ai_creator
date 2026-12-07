package com.opc.server.repository;

import com.opc.server.entity.AiCreationWorkflow;
import com.opc.server.entity.enums.AiWorkflowStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface AiCreationWorkflowRepository extends JpaRepository<AiCreationWorkflow, Long> {

    Optional<AiCreationWorkflow> findByWorkflowNoAndUserIdAndDeletedFalse(String workflowNo, Long userId);

    List<AiCreationWorkflow> findByStatusInAndDeletedFalse(Collection<AiWorkflowStatus> statuses);
}