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
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Repairs older H2 databases created before TEXT_TO_AUDIO was added to t_skill.
 *
 * <p>Hibernate update mode does not alter existing check constraints. The old
 * database therefore rejects CosyVoice skill rows even though the entity enum
 * already contains TEXT_TO_AUDIO.
 */
@Component
@Order(0)
public class H2SkillTypeMigration implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(H2SkillTypeMigration.class);
    private static final String NEW_CONSTRAINT = "CHK_T_SKILL_TYPE_AUDIO";

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    public H2SkillTypeMigration(DataSource dataSource, JdbcTemplate jdbcTemplate) {
        this.dataSource = dataSource;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (!isH2()) {
            return;
        }

        List<Map<String, Object>> checks = jdbcTemplate.queryForList(
                "SELECT CONSTRAINT_NAME, CHECK_CLAUSE FROM INFORMATION_SCHEMA.CHECK_CONSTRAINTS");
        for (Map<String, Object> check : checks) {
            String name = String.valueOf(check.get("CONSTRAINT_NAME"));
            String clause = String.valueOf(check.get("CHECK_CLAUSE")).toUpperCase(Locale.ROOT);
            if (!clause.contains("\"TYPE\" IN") || clause.contains("TEXT_TO_AUDIO")) {
                continue;
            }

            jdbcTemplate.execute("ALTER TABLE t_skill DROP CONSTRAINT \"" + name + "\"");
            jdbcTemplate.execute("ALTER TABLE t_skill ADD CONSTRAINT " + NEW_CONSTRAINT
                    + " CHECK (type IN ('TEXT_TO_IMAGE','IMAGE_TO_VIDEO','TEXT_TO_AUDIO'))");
            log.info("Migrated H2 t_skill type constraint {} -> {}", name, NEW_CONSTRAINT);
            return;
        }
    }

    private boolean isH2() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return connection.getMetaData().getDatabaseProductName()
                    .toLowerCase(Locale.ROOT).contains("h2");
        }
    }
}