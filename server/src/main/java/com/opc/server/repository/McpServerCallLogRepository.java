package com.opc.server.repository;

import com.opc.server.entity.McpServerCallLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface McpServerCallLogRepository extends JpaRepository<McpServerCallLog, Long> {
}
