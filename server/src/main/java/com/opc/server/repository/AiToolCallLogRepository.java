package com.opc.server.repository;

import com.opc.server.entity.AiToolCallLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AiToolCallLogRepository extends JpaRepository<AiToolCallLog, Long> {

    long countBySessionIdAndUserId(Long sessionId, Long userId);

    List<AiToolCallLog> findBySessionIdAndUserIdOrderByIdAsc(Long sessionId, Long userId);
}
