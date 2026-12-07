package com.opc.server.repository;

import com.opc.server.entity.AiToolCallLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AiToolCallLogRepository extends JpaRepository<AiToolCallLog, Long> {

    long countBySessionIdAndUserId(Long sessionId, Long userId);
}
