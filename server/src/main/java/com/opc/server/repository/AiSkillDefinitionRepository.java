package com.opc.server.repository;

import com.opc.server.entity.AiSkillDefinition;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AiSkillDefinitionRepository extends JpaRepository<AiSkillDefinition, Long> {
    Optional<AiSkillDefinition> findByCode(String code);
    List<AiSkillDefinition> findByStatusOrderByIdAsc(String status);
    List<AiSkillDefinition> findAllByOrderByIdAsc();
}
