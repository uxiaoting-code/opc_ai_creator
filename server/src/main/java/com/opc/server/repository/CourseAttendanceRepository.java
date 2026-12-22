package com.opc.server.repository;

import com.opc.server.entity.CourseAttendance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface CourseAttendanceRepository extends JpaRepository<CourseAttendance, Long> {

    Optional<CourseAttendance> findByEnrollmentId(Long enrollmentId);

    boolean existsByEnrollmentId(Long enrollmentId);
}
