package com.opc.server.repository;

import com.opc.server.entity.CourseLearningProgress;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CourseLearningProgressRepository extends JpaRepository<CourseLearningProgress, Long> {

    Optional<CourseLearningProgress> findByEnrollmentIdAndLessonId(Long enrollmentId, Long lessonId);

    List<CourseLearningProgress> findByEnrollmentId(Long enrollmentId);
}
