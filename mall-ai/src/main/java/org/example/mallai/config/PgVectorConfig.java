package org.example.mallai.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

/**
 * PgVector 次数据源配置（标准 Spring Boot 多数据源模式）
 *
 * 主数据源：spring.datasource（MySQL，Spring Boot 自动配置，默认 @Primary）
 * 次数据源：pgVectorDataSource（PostgreSQL + pgvector，显式配置）
 */
@Configuration
public class PgVectorConfig {

    @Value("${pgvector.host:localhost}")
    private String host;

    @Value("${pgvector.port:5432}")
    private int port;

    @Value("${pgvector.database:mall_vector}")
    private String database;

    @Value("${pgvector.username:postgres}")
    private String username;

    @Value("${pgvector.password:123456}")
    private String password;

    @Bean(name = "pgVectorDataSource")
    public DataSource pgVectorDataSource() {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(String.format("jdbc:postgresql://%s:%d/%s", host, port, database));
        config.setUsername(username);
        config.setPassword(password);
        config.setMaximumPoolSize(5);
        config.setMinimumIdle(1);
        config.setConnectionTimeout(10000);
        config.setIdleTimeout(300000);
        return new HikariDataSource(config);
    }

    @Bean(name = "pgJdbcTemplate")
    public JdbcTemplate pgJdbcTemplate(@Qualifier("pgVectorDataSource") DataSource ds) {
        return new JdbcTemplate(ds);
    }
}
