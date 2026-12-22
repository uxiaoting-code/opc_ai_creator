package com.opc.server.repository;

import com.opc.server.entity.CourseLesson;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CourseLessonRepository extends JpaRepository<CourseLesson, Long> {

    List<CourseLesson> findByCourseIdAndDeletedFalseOrderBySortOrderAscIdAsc(Long courseId);

    Optional<CourseLesson> findByIdAndDeletedFalse(Long id);

    long countByCourseIdAndDeletedFalse(Long courseId);
}
