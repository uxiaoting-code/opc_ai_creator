package com.opc.server.repository;

import com.opc.server.entity.AiSkillVersion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface AiSkillVersionRepository extends JpaRepository<AiSkillVersion, Long> {
    Optional<AiSkillVersion> findBySkillIdAndVersionNo(Long skillId, Integer versionNo);
}
