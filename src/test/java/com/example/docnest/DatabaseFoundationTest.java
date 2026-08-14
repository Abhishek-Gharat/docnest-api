package com.example.docnest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

class DatabaseFoundationTest extends AbstractIntegrationTest {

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