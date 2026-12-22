package com.opc.server.repository;

import com.opc.server.entity.CourseSession;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CourseSessionRepository extends JpaRepository<CourseSession, Long> {

    List<CourseSession> findByCourseIdAndDeletedFalseOrderBySortOrderAscStartAtAscIdAsc(Long courseId);

    Optional<CourseSession> findByIdAndDeletedFalse(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from CourseSession s where s.id = :id")
    Optional<CourseSession> findByIdForUpdate(@Param("id") Long id);

    long countByCourseIdAndDeletedFalse(Long courseId);

    boolean existsBySessionNo(String sessionNo);
}
