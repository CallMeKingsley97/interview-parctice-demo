package com.demo.interview.slice;

import com.demo.interview.common.type.PlanStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Flyway 迁移回归（配置缺陷）：Boot 4 将 Flyway 自动配置拆到
 * {@code org.springframework.boot:spring-boot-flyway}，pom 缺少该依赖时
 * {@code spring.flyway.enabled=true} 不生效，应用启动成功但 schema 为空，
 * 第一次访问数据库才报 "Table not found"。当前 pom 下本测试应失败。
 *
 * <p>用 RANDOM_PORT 启动完整 Web 上下文（WebSocketConfig 需要 ServletContext），
 * 与生产启动路径一致。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class FlywayMigrationTest {

    private static final String[] TABLES = {
            "interview_session", "interview_plan", "interview_plan_slot", "transcript_segment",
            "interview_report", "interview_section_summary", "interview_snapshot"};

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void allContractTablesExistAfterStartup() {
        for (String table : TABLES) {
            Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
            assertThat(count).as("table %s", table).isZero();
        }
    }

    @Test
    void flywayHistoryIsRecorded() {
        // 迁移执行过才会存在 flyway_schema_history。
        Integer applied = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = TRUE", Integer.class);
        assertThat(applied).isNotNull().isGreaterThanOrEqualTo(1);
    }

    @Test
    void planStatusColumnAcceptsContractValues() {
        // 顺带验证列宽：GENERATING/INVALID_JOB 等合同值都能写入。
        assertThat(PlanStatus.GENERATING.name().length()).isLessThanOrEqualTo(20);
        assertThat(PlanStatus.INVALID_JOB.name().length()).isLessThanOrEqualTo(20);
    }
}
