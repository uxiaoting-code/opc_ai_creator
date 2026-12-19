package com.opc.server.init;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * MCP 标准协议新增字段的幂等迁移。
 *
 * <p>H2 由 Hibernate ddl-auto=update 自动补列；MySQL 交付配置为 ddl-auto=none，
 * 已有数据卷不会重新执行 schema.sql。这里先探测列，再对缺失列做 ALTER。
 */
@Component
@Order(0)
public class McpSchemaMigration implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(McpSchemaMigration.class);

    private final JdbcTemplate jdbcTemplate;

    public McpSchemaMigration(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean protocolVersionExists = columnExists("protocol_version");
        boolean lastErrorExists = columnExists("last_error");
        if (protocolVersionExists && lastErrorExists) {
            return;
        }
        if (!protocolVersionExists) {
            jdbcTemplate.execute(
                    "ALTER TABLE t_mcp_server ADD COLUMN protocol_version VARCHAR(40) NULL");
        }
        if (!lastErrorExists) {
            jdbcTemplate.execute(
                    "ALTER TABLE t_mcp_server ADD COLUMN last_error VARCHAR(1000) NULL");
        }
        log.info("MCP 数据表迁移完成：已补充协议版本/最近错误字段");
    }

    private boolean columnExists(String column) {
        try {
            jdbcTemplate.query(
                    "SELECT " + column + " FROM t_mcp_server WHERE 1 = 0",
                    resultSet -> {
                        // 无结果；能执行到这里说明列存在。
                    });
            return true;
        } catch (Exception missingOrUnreadable) {
            return false;
        }
    }
}
