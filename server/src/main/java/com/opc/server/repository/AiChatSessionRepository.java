package com.opc.server.repository;

import com.opc.server.entity.AiChatSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface AiChatSessionRepository extends JpaRepository<AiChatSession, Long> {

    Optional<AiChatSession> findBySessionNoAndUserIdAndDeletedFalse(String sessionNo, Long userId);
}