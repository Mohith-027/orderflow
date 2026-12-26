package io.github.mohith027.orderflow.quote;

import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("postgres")
@ActiveProfiles("postgres")
@TestPropertySource(properties = {"spring.datasource.url=${ORDERFLOW_TEST_DB_URL}",
        "spring.jpa.properties.hibernate.generate_statistics=true"})
class PostgresQuoteApiTests extends QuoteApiTests {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void repeatedMigrationLeavesExistingRowsIntact(@Autowired Flyway flyway) {
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        assertThat(jdbc.queryForObject("select count(*) from products where sku = 'PEN-01'", Long.class))
                .isEqualTo(1L);
    }

    @Test
    void fetchesMultipleQuotePricesInOneStatement(@Autowired EntityManagerFactory persistence) throws Exception {
        var statistics = persistence.unwrap(SessionFactory.class).getStatistics();
        long before = statistics.getPrepareStatementCount();
        submit("""
                {"items":[{"sku":"PEN-01","quantity":1},{"sku":"MUG-01","quantity":1}]}
                """).andExpect(status().isOk())
                .andExpect(jsonPath("$.subtotalPaise").value(26525));
        assertThat(statistics.getPrepareStatementCount() - before).isEqualTo(1);
    }

    @Test
    @Transactional
    void updatedCataloguePriceReachesCheckout() throws Exception {
        jdbc.update("update products set unit_price_paise = ? where sku = ?", 1601L, "PEN-01");
        submit("""
                {"items":[{"sku":"PEN-01","quantity":2}]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subtotalPaise").value(3202));
    }

    @Test
    @Transactional
    void rejectsNegativePricesAtTheDatabaseBoundary() {
        assertThatThrownBy(() -> jdbc.update("update products set unit_price_paise = -1 where sku = 'PEN-01'"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @Transactional
    void rejectsInvalidSkusAtTheDatabaseBoundary() {
        assertThatThrownBy(() -> jdbc.update(
                "insert into products(sku, name, unit_price_paise) values ('bad sku', 'Pen', 500)"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
