package com.example.docnest;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * Shared pgvector Testcontainer for all integration tests. The container is a JVM-wide
 * singleton (started once, reused by every Spring context) so the suite never runs more
 * than one Postgres instance at a time. Tenants are random per test, so tenant scoping
 * keeps tests isolated on one shared database.
 */
@SpringBootTest
@AutoConfigureMockMvc
public abstract class AbstractIntegrationTest {

	static final String TENANT_HEADER = "X-Tenant-Id";

	static final PostgreSQLContainer<?> postgres;

	private static final String TEST_UPLOAD_DIR;

	static {
		try {
			Path tempUploadDir = Files.createTempDirectory("docnest-test-uploads");
			TEST_UPLOAD_DIR = tempUploadDir.toString();
			postgres = new PostgreSQLContainer<>("pgvector/pgvector:0.8.6-pg16")
					.withDatabaseName("documentqa")
					.withUsername("documentqa")
					.withPassword("change-me");
			postgres.start();
		} catch (Exception e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	@DynamicPropertySource
	static void registerProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
		registry.add("app.upload.dir", () -> TEST_UPLOAD_DIR);
	}

	@Autowired
	protected MockMvc mockMvc;

	protected String tenantId;

	@BeforeEach
	void newTenant() {
		tenantId = UUID.randomUUID().toString();
	}
}