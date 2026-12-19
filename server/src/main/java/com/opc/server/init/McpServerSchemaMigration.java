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

/** MySQL 旧库补建 PAT 与外部 MCP 调用审计表；H2 由 Hibernate 自动建表。 */
@Component
@Order(0)
public class McpServerSchemaMigration implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(McpServerSchemaMigration.class);
    private final DataSource dataSource;
    private final JdbcTemplate jdbc;

    public McpServerSchemaMigration(DataSource dataSource, JdbcTemplate jdbc) {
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
                CREATE TABLE IF NOT EXISTS t_user_access_token (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  user_id BIGINT NOT NULL,
                  name VARCHAR(100) NOT NULL,
                  token_prefix VARCHAR(32) NOT NULL,
                  token_hash VARCHAR(64) NOT NULL,
                  scopes VARCHAR(500) NOT NULL,
                  expires_at DATETIME NOT NULL,
                  last_used_at DATETIME NULL,
                  revoked_at DATETIME NULL,
                  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                  PRIMARY KEY (id), UNIQUE KEY uk_user_access_token_hash (token_hash),
                  KEY idx_user_access_token_user (user_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS t_mcp_server_call_log (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  user_id BIGINT NOT NULL,
                  token_id BIGINT NOT NULL,
                  tool_name VARCHAR(100) NOT NULL,
                  input_json VARCHAR(4000) NULL,
                  success TINYINT NOT NULL,
                  elapsed_ms BIGINT NULL,
                  error_msg VARCHAR(1000) NULL,
                  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                  PRIMARY KEY (id), KEY idx_mcp_server_call_user (user_id, created_at),
                  KEY idx_mcp_server_call_token (token_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        log.info("MySQL MCP Server 数据表检查完成");
    }
}
