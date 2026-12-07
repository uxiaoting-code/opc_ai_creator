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
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Upgrades the H2 enum column when new workflow step types are introduced.
 *
 * <p>Hibernate update mode does not expand an existing H2 ENUM column. Without
 * this migration, older local databases reject SELECT_RECENT_WORK even though
 * the Java enum already supports it.
 */
@Component
@Order(1)
public class H2WorkflowStepTypeMigration implements ApplicationRunner {

    private static final Logger log =
            LoggerFactory.getLogger(H2WorkflowStepTypeMigration.class);

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    public H2WorkflowStepTypeMigration(DataSource dataSource,
                                       JdbcTemplate jdbcTemplate) {
        this.dataSource = dataSource;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (!isH2()) return;

        List<Map<String, Object>> columns = jdbcTemplate.queryForList("""
                SELECT DATA_TYPE
                  FROM INFORMATION_SCHEMA.COLUMNS
                 WHERE TABLE_NAME = 'T_AI_CREATION_WORKFLOW_STEP'
                   AND COLUMN_NAME = 'STEP_TYPE'
                """);
        if (columns.isEmpty()) return;

        String dataType = String.valueOf(columns.get(0).get("DATA_TYPE"))
                .toUpperCase(Locale.ROOT);
        if (!dataType.contains("ENUM")) return;

        jdbcTemplate.execute("""
                ALTER TABLE t_ai_creation_workflow_step
                ALTER COLUMN step_type VARCHAR(30)
                """);
        log.info("Migrated H2 workflow step_type from ENUM to VARCHAR");
    }

    private boolean isH2() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            return connection.getMetaData().getDatabaseProductName()
                    .toLowerCase(Locale.ROOT).contains("h2");
        }
    }
}
