package com.opc.server.repository;

import com.opc.server.entity.AiSkillRun;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface AiSkillRunRepository extends JpaRepository<AiSkillRun, Long> {
    Optional<AiSkillRun> findByRunNoAndUserId(String runNo, Long userId);
}
