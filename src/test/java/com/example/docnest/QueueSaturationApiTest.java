package com.example.docnest;

import com.example.docnest.ingestion.application.IngestionWorker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * With one worker and zero queue capacity, a second upload must be rejected with 503
 * and its reservation must be compensated (no orphan row).
 */
@TestPropertySource(properties = {
		"app.ingestion.workers=1",
		"app.ingestion.queue-capacity=0"
})
class QueueSaturationApiTest extends AbstractIntegrationTest {

	@MockitoBean
	IngestionWorker worker;

	@Autowired
	JdbcTemplate jdbcTemplate;

	private final CountDownLatch workerCalled = new CountDownLatch(1);
	private final CountDownLatch releaseWorker = new CountDownLatch(1);

	@BeforeEach
	void setUp() {
		reset(worker);
		doAnswer(invocation -> {
			workerCalled.countDown();
			releaseWorker.await(30, TimeUnit.SECONDS);
			return null;
		}).when(worker).ingest(any());
	}

	@AfterEach
	void release() {
		releaseWorker.countDown();
	}

	@Test
	void queueSaturationReturns503RetryAfterAndCompensates() throws Exception {
		mockMvc.perform(multipart("/api/v1/documents")
						.file(TestFiles.textFile("first.txt", "First upload"))
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isAccepted());
		assertThat(workerCalled.await(10, TimeUnit.SECONDS)).isTrue();

		mockMvc.perform(multipart("/api/v1/documents")
						.file(TestFiles.textFile("second.txt", "Second upload"))
						.header(TENANT_HEADER, tenantId))
				.andExpect(status().isServiceUnavailable())
				.andExpect(header().string("Retry-After", "30"))
				.andExpect(jsonPath("$.code").value("INGESTION_QUEUE_FULL"));

		Long count = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM documents WHERE tenant_id = ?", Long.class,
				UUID.fromString(tenantId));
		assertThat(count).isEqualTo(1);
	}
}