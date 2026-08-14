package com.example.docnest.common.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Configuration
@EnableConfigurationProperties(AppProperties.class)
public class AppConfig {

	@Bean
	Path uploadDir(AppProperties properties) throws IOException {
		Path dir = Path.of(properties.upload().dir()).toAbsolutePath().normalize();
		Files.createDirectories(dir);
		return dir;
	}

	@Bean
	ThreadPoolTaskExecutor ingestionExecutor(AppProperties properties) {
		ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
		executor.setCorePoolSize(properties.ingestion().workers());
		executor.setMaxPoolSize(properties.ingestion().workers());
		executor.setQueueCapacity(properties.ingestion().queueCapacity());
		executor.setThreadNamePrefix("ingestion-");
		executor.setWaitForTasksToCompleteOnShutdown(false);
		return executor;
	}
}