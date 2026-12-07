package com.opc.server.repository;

import com.opc.server.entity.AiChatMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AiChatMessageRepository extends JpaRepository<AiChatMessage, Long> {

    List<AiChatMessage> findBySessionIdAndUserIdAndDeletedFalseOrderByCreatedAtDescIdDesc(
            Long sessionId, Long userId, Pageable pageable);

    List<AiChatMessage> findBySessionIdAndUserIdAndDeletedFalseOrderByCreatedAtAscIdAsc(
            Long sessionId, Long userId);
}