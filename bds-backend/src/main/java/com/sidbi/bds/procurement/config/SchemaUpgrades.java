package com.sidbi.bds.procurement.config;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Schema changes that ddl-auto=update cannot make on its own (it never drops constraints).
 * Each statement is idempotent: a failure means the change is already in place.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class SchemaUpgrades implements ApplicationRunner {

    private final JdbcTemplate jdbc;

    @Override
    public void run(ApplicationArguments args) {
        // A provider may now submit several quotations for the same RFQ.
        tryExecute("ALTER TABLE quotations DROP CONSTRAINT uk_quotation_rfq_seller");
    }

    private void tryExecute(String sql) {
        try {
            jdbc.execute(sql);
        } catch (DataAccessException alreadyApplied) {
            // Constraint absent (fresh schema or already dropped).
        }
    }
}
