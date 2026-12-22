package com.opc.server.repository;

import com.opc.server.entity.CourseAssessment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface CourseAssessmentRepository extends JpaRepository<CourseAssessment, Long> {

    Optional<CourseAssessment> findByEnrollmentId(Long enrollmentId);
}
