package com.opc.server.repository;

import com.opc.server.entity.Course;
import com.opc.server.entity.enums.CourseStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CourseRepository extends JpaRepository<Course, Long> {

    List<Course> findByDeletedFalseOrderBySortOrderAscIdDesc();

    List<Course> findByStatusAndDeletedFalseOrderBySortOrderAscIdDesc(CourseStatus status);

    Optional<Course> findByIdAndDeletedFalse(Long id);

    boolean existsByCourseNo(String courseNo);

    long countByDeletedFalse();
}
