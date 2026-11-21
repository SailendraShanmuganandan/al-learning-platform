package com.allearning.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.io.BufferedReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

@SpringBootApplication
@EnableScheduling
public class BackendApplication {

	public static void main(String[] args) {
		loadDotEnv();
		SpringApplication.run(BackendApplication.class, args);
	}

	/**
	 * Automatically loads key-value pairs from a local .env file (if present)
	 * into System properties so Spring Boot can resolve ${VAR_NAME} placeholders
	 * without requiring manual IDE configuration or storing secrets in git.
	 */
	private static void loadDotEnv() {
		List<Path> candidateLocations = List.of(
				Paths.get(".env"),
				Paths.get("..", ".env"),
				Paths.get(System.getProperty("user.dir", "."), ".env"),
				Paths.get(System.getProperty("user.dir", "."), "..", ".env")
		);

		for (Path path : candidateLocations) {
			if (Files.isRegularFile(path)) {
				try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
					String line;
					while ((line = reader.readLine()) != null) {
						line = line.trim();
						if (line.isEmpty() || line.startsWith("#")) {
							continue;
						}
						int equalsIndex = line.indexOf('=');
						if (equalsIndex > 0) {
							String key = line.substring(0, equalsIndex).trim();
							String value = line.substring(equalsIndex + 1).trim();
							// Strip optional enclosing quotes
							if ((value.startsWith("\"") && value.endsWith("\"")) ||
									(value.startsWith("'") && value.endsWith("'"))) {
								value = value.substring(1, value.length() - 1);
							}
							// Only set if not already provided by system environment or flags
							if (System.getProperty(key) == null && System.getenv(key) == null) {
								System.setProperty(key, value);
							}
						}
					}
				} catch (Exception ignored) {
					// Fall through silently if .env cannot be read
				}
				break;
			}
		}
	}
}
