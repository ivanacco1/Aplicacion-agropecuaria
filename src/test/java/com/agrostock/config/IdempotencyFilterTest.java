package com.agrostock.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.sql.DataSource;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class IdempotencyFilterTest {

    private IdempotencyFilter filter;

    @BeforeEach
    void setUp() {
        DataSource ds = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        JdbcClient jdbcClient = JdbcClient.create(ds);
        jdbcClient.sql("""
            CREATE TABLE idempotency_keys (
                idempotency_key TEXT NOT NULL,
                method TEXT NOT NULL,
                path TEXT NOT NULL,
                status_code INTEGER NOT NULL,
                response_body TEXT,
                created_at TEXT DEFAULT (datetime('now', 'localtime')),
                PRIMARY KEY (idempotency_key, method, path)
            )
        """).update();
        filter = new IdempotencyFilter(jdbcClient);
    }

    @Test
    @DisplayName("IdempotencyFilter debe reproducir la respuesta guardada sin re-ejecutar la mutación")
    void testReplaysCachedResponseForSameKey() throws Exception {
        AtomicInteger executions = new AtomicInteger(0);

        MockHttpServletRequest req1 = new MockHttpServletRequest("POST", "/api/animals/1/weigh");
        req1.addHeader("X-Idempotency-Key", "key-123");
        MockHttpServletResponse res1 = new MockHttpServletResponse();

        filter.doFilter(req1, res1, (req, res) -> {
            executions.incrementAndGet();
            ((jakarta.servlet.http.HttpServletResponse) res).setStatus(200);
            res.getWriter().write("{\"status\":\"success\",\"new_weight\":450}");
        });

        MockHttpServletRequest req2 = new MockHttpServletRequest("POST", "/api/animals/1/weigh");
        req2.addHeader("X-Idempotency-Key", "key-123");
        MockHttpServletResponse res2 = new MockHttpServletResponse();

        filter.doFilter(req2, res2, (req, res) -> {
            executions.incrementAndGet();
        });

        assertEquals(1, executions.get());
        assertEquals(200, res2.getStatus());
        assertEquals("{\"status\":\"success\",\"new_weight\":450}", res2.getContentAsString());
    }
}
