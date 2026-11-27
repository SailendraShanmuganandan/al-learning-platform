package com.allearning.backend.learning.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.security.SecureRandom;
import java.util.random.RandomGenerator;

@Configuration
public class RandomGeneratorConfig {

    @Bean
    @ConditionalOnMissingBean
    public RandomGenerator randomGenerator() {
        try {
            return RandomGenerator.getDefault();
        } catch (IllegalArgumentException ex) {
            // Minimal JREs (e.g., eclipse-temurin:21-jre-alpine) may omit jdk.random
            return new SecureRandom();
        }
    }
}

