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

/** MySQL 旧库补建新 Agent Skill 表；H2 由 Hibernate 自动更新。 */
@Component
@Order(0)
public class AgentSkillSchemaMigration implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(AgentSkillSchemaMigration.class);
    private final DataSource dataSource;
    private final JdbcTemplate jdbc;

    public AgentSkillSchemaMigration(DataSource dataSource, JdbcTemplate jdbc) {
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
        if (!mysql) {
            try {
                jdbc.execute("""
                        UPDATE t_ai_skill_definition
                        SET published_version = current_version
                        WHERE status = 'PUBLISHED' AND published_version IS NULL
                        """);
            } catch (Exception ignored) {
                // 首次建表时可能尚无记录。
            }
            return;
        }
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS t_ai_skill_definition (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  code VARCHAR(80) NOT NULL, name VARCHAR(100) NOT NULL,
                  category VARCHAR(40) NOT NULL, description VARCHAR(500) NULL,
                  icon VARCHAR(20) NULL, status VARCHAR(20) NOT NULL,
                  current_version INT NOT NULL, published_version INT NULL, created_by VARCHAR(50) NULL,
                  created_at DATETIME NOT NULL, updated_at DATETIME NOT NULL,
                  PRIMARY KEY (id), UNIQUE KEY uk_ai_skill_code (code)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        try {
            jdbc.query("SELECT published_version FROM t_ai_skill_definition WHERE 1=0", rs -> {});
        } catch (Exception missing) {
            jdbc.execute("ALTER TABLE t_ai_skill_definition ADD COLUMN published_version INT NULL");
        }
        jdbc.execute("""
                UPDATE t_ai_skill_definition
                SET published_version = current_version
                WHERE status = 'PUBLISHED' AND published_version IS NULL
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS t_ai_skill_version (
                  id BIGINT NOT NULL AUTO_INCREMENT, skill_id BIGINT NOT NULL,
                  version_no INT NOT NULL, instructions_md TEXT NOT NULL,
                  manifest_json TEXT NOT NULL, change_note VARCHAR(500) NULL,
                  created_by VARCHAR(50) NULL, created_at DATETIME NOT NULL,
                  updated_at DATETIME NOT NULL, PRIMARY KEY (id),
                  KEY idx_ai_skill_version_skill (skill_id, version_no)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS t_ai_skill_run (
                  id BIGINT NOT NULL AUTO_INCREMENT, run_no VARCHAR(48) NOT NULL,
                  user_id BIGINT NOT NULL, session_no VARCHAR(64) NULL,
                  skill_code VARCHAR(80) NOT NULL, skill_version INT NOT NULL,
                  order_id BIGINT NULL, status VARCHAR(30) NOT NULL,
                  input_message VARCHAR(2000) NOT NULL, plan_json TEXT NULL,
                  result_task_id BIGINT NULL, error_msg VARCHAR(1000) NULL,
                  elapsed_ms BIGINT NULL, created_at DATETIME NOT NULL,
                  updated_at DATETIME NOT NULL, PRIMARY KEY (id),
                  UNIQUE KEY uk_ai_skill_run_no (run_no),
                  KEY idx_ai_skill_run_user (user_id, created_at)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        log.info("MySQL Agent Skill 数据表检查完成");
    }
}
