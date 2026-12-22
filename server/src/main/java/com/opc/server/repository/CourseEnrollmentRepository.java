package com.opc.server.repository;

import com.opc.server.entity.CourseEnrollment;
import com.opc.server.entity.enums.CourseEnrollmentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CourseEnrollmentRepository extends JpaRepository<CourseEnrollment, Long> {

    Optional<CourseEnrollment> findByIdAndUserId(Long id, Long userId);

    Optional<CourseEnrollment> findByEnrollmentNo(String enrollmentNo);

    List<CourseEnrollment> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);

    List<CourseEnrollment> findByUserIdAndCourseIdAndStatusOrderByCreatedAtDescIdDesc(
            Long userId, Long courseId, CourseEnrollmentStatus status);

    Optional<CourseEnrollment> findFirstByUserIdAndCourseIdAndSessionIdIsNullAndStatusOrderByCreatedAtDescIdDesc(
            Long userId, Long courseId, CourseEnrollmentStatus status);

    Optional<CourseEnrollment> findFirstByUserIdAndSessionIdAndStatusOrderByCreatedAtDescIdDesc(
            Long userId, Long sessionId, CourseEnrollmentStatus status);

    long countBySessionIdAndStatus(Long sessionId, CourseEnrollmentStatus status);

    boolean existsByCourseIdAndStatus(Long courseId, CourseEnrollmentStatus status);

    boolean existsBySessionIdAndStatus(Long sessionId, CourseEnrollmentStatus status);

    boolean existsByEnrollmentNo(String enrollmentNo);

    @Query("""
            select e from CourseEnrollment e
             where (:courseId is null or e.courseId = :courseId)
               and (:sessionId is null or e.sessionId = :sessionId)
               and (:status is null or e.status = :status)
             order by e.createdAt desc, e.id desc
            """)
    Page<CourseEnrollment> search(
            @Param("courseId") Long courseId,
            @Param("sessionId") Long sessionId,
            @Param("status") CourseEnrollmentStatus status,
            Pageable pageable);
}
