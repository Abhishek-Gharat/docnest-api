package com.example.docnest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
class DatabaseFoundationTest {

	@Container
	static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("pgvector/pgvector:0.8.6-pg16")
			.withDatabaseName("documentqa")
			.withUsername("documentqa")
			.withPassword("change-me");

	@DynamicPropertySource
	static void registerProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
	}

	@Autowired
	DataSource dataSource;

	@Test
	void contextLoads() {
		assertThat(dataSource).isNotNull();
	}

	@Test
	void flywayMigrationRan() throws Exception {
		try (Connection connection = dataSource.getConnection();
			 Statement statement = connection.createStatement();
			 ResultSet resultSet = statement.executeQuery(
					 "SELECT COUNT(*) FROM flyway_schema_history WHERE installed_rank > 0")) {
			resultSet.next();
			int migrationCount = resultSet.getInt(1);
			assertThat(migrationCount).isGreaterThan(0);
		}
	}

	@Test
	void vectorExtensionExists() throws Exception {
		try (Connection connection = dataSource.getConnection();
			 Statement statement = connection.createStatement();
			 ResultSet resultSet = statement.executeQuery(
					 "SELECT COUNT(*) FROM pg_extension WHERE extname = 'vector'")) {
			resultSet.next();
			int count = resultSet.getInt(1);
			assertThat(count).isEqualTo(1);
		}
	}
}
