package com.opc.server.init;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;

/** MySQL 旧库增量创建课程域数据表；H2 由 Hibernate 自动建表。 */
@Component
@Order(0)
public class CourseSchemaMigration implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CourseSchemaMigration.class);

    private final DataSource dataSource;
    private final JdbcTemplate jdbc;

    public CourseSchemaMigration(DataSource dataSource, JdbcTemplate jdbc) {
        this.dataSource = dataSource;
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        boolean mysql;
        try (Connection connection = dataSource.getConnection()) {
            mysql = connection.getMetaData().getDatabaseProductName()
                    .toLowerCase().contains("mysql");
        }
        if (!mysql) return;

        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS t_course (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  course_no VARCHAR(40) NOT NULL,
                  title VARCHAR(160) NOT NULL,
                  subtitle VARCHAR(500) NULL,
                  description TEXT NULL,
                  course_type VARCHAR(20) NOT NULL DEFAULT 'ONLINE',
                  cover_url VARCHAR(1000) NULL,
                  teacher_name VARCHAR(80) NULL,
                  teacher_title VARCHAR(120) NULL,
                  teacher_bio VARCHAR(1000) NULL,
                  highlights_json JSON NULL,
                  pass_score INT NOT NULL DEFAULT 80,
                  status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
                  sort_order INT NOT NULL DEFAULT 0,
                  deleted TINYINT(1) NOT NULL DEFAULT 0,
                  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_course_no (course_no),
                  KEY idx_course_status (status, deleted, sort_order)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS t_course_session (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  course_id BIGINT NOT NULL,
                  session_no VARCHAR(40) NOT NULL,
                  city VARCHAR(80) NOT NULL,
                  term VARCHAR(80) NOT NULL,
                  start_at DATETIME NOT NULL,
                  end_at DATETIME NOT NULL,
                  address VARCHAR(500) NOT NULL,
                  teacher_name VARCHAR(80) NULL,
                  capacity INT NOT NULL,
                  checkin_start_at DATETIME NULL,
                  checkin_end_at DATETIME NULL,
                  status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
                  sort_order INT NOT NULL DEFAULT 0,
                  deleted TINYINT(1) NOT NULL DEFAULT 0,
                  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_course_session_no (session_no),
                  KEY idx_course_session_course (course_id, deleted, sort_order)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS t_course_lesson (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  course_id BIGINT NOT NULL,
                  chapter_title VARCHAR(160) NULL,
                  title VARCHAR(180) NOT NULL,
                  summary TEXT NULL,
                  teacher_name VARCHAR(80) NULL,
                  duration_seconds INT NOT NULL DEFAULT 0,
                  video_source VARCHAR(20) NOT NULL DEFAULT 'URL',
                  video_url VARCHAR(1000) NULL,
                  cover_url VARCHAR(1000) NULL,
                  preview_allowed TINYINT(1) NOT NULL DEFAULT 0,
                  sort_order INT NOT NULL DEFAULT 0,
                  deleted TINYINT(1) NOT NULL DEFAULT 0,
                  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  KEY idx_course_lesson_course (course_id, deleted, sort_order)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS t_course_enrollment (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  dedupe_key VARCHAR(80) NOT NULL,
                  enrollment_no VARCHAR(32) NOT NULL,
                  user_id BIGINT NOT NULL,
                  course_id BIGINT NOT NULL,
                  session_id BIGINT NULL,
                  status VARCHAR(20) NOT NULL DEFAULT 'ENROLLED',
                  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_course_enrollment_no (enrollment_no),
                  UNIQUE KEY uk_course_enrollment_dedupe (dedupe_key),
                  KEY idx_course_enrollment_user (user_id, course_id, status),
                  KEY idx_course_enrollment_session (session_id, status)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS t_course_attendance (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  enrollment_id BIGINT NOT NULL,
                  user_id BIGINT NOT NULL,
                  session_id BIGINT NOT NULL,
                  checked_in_at DATETIME NOT NULL,
                  checked_in_by BIGINT NOT NULL,
                  method VARCHAR(20) NOT NULL DEFAULT 'CODE',
                  remark VARCHAR(500) NULL,
                  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_course_attendance_enrollment (enrollment_id),
                  KEY idx_course_attendance_session (session_id, checked_in_at)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS t_course_assessment (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  enrollment_id BIGINT NOT NULL,
                  user_id BIGINT NOT NULL,
                  course_id BIGINT NOT NULL,
                  score INT NOT NULL,
                  is_passed TINYINT(1) NOT NULL DEFAULT 0,
                  comment VARCHAR(1000) NULL,
                  assessed_by BIGINT NOT NULL,
                  assessed_at DATETIME NOT NULL,
                  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_course_assessment_enrollment (enrollment_id),
                  KEY idx_course_assessment_course (course_id, is_passed)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS t_course_learning_progress (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  enrollment_id BIGINT NOT NULL,
                  user_id BIGINT NOT NULL,
                  lesson_id BIGINT NOT NULL,
                  progress_seconds INT NOT NULL DEFAULT 0,
                  completed TINYINT(1) NOT NULL DEFAULT 0,
                  last_viewed_at DATETIME NULL,
                  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_course_progress_enrollment_lesson (enrollment_id, lesson_id),
                  KEY idx_course_progress_user (user_id, lesson_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        log.info("MySQL 课程域数据表检查完成");
    }
}
