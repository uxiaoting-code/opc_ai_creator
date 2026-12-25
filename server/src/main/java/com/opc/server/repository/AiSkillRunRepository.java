package com.opc.server.repository;

import com.opc.server.entity.AiSkillRun;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;

@Repository
public interface AiSkillRunRepository extends JpaRepository<AiSkillRun, Long> {
    Optional<AiSkillRun> findByRunNoAndUserId(String runNo, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from AiSkillRun r where r.runNo = :runNo and r.userId = :userId")
    Optional<AiSkillRun> findByRunNoAndUserIdForUpdate(String runNo, Long userId);
}
