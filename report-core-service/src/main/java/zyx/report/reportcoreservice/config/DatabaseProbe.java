package zyx.report.reportcoreservice.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class DatabaseProbe implements CommandLineRunner {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(String... args) {

        Integer one = jdbcTemplate.queryForObject("select 1", Integer.class);
        String db = jdbcTemplate.queryForObject("select database()", String.class);
        log.info("数据库连接正常：select 1 = {}，当前库 = {}", one, db);
    }
}
