package com.allearning.backend.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:policytermstestdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false"
})
public class PolicyAndTermsIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private FilterChainProxy springSecurityFilterChain;

    @Autowired
    private UserRepository userRepository;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilter(springSecurityFilterChain)
                .build();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("Registration rejects when acceptTerms is missing or false with 400 Bad Request")
    void testRegistrationRejectsWhenTermsNotAccepted() throws Exception {
        Map<String, Object> payloadWithoutTerms = new HashMap<>();
        payloadWithoutTerms.put("fullName", "Student One");
        payloadWithoutTerms.put("email", "student1@example.com");
        payloadWithoutTerms.put("password", "Pass123!word");
        payloadWithoutTerms.put("acceptTerms", false);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payloadWithoutTerms)))
                .andExpect(status().isBadRequest());

        assertTrue(userRepository.findByEmailIgnoreCase("student1@example.com").isEmpty());
    }

    @Test
    @DisplayName("Registration succeeds and records terms_accepted_at and terms_version when acceptTerms is true")
    void testRegistrationSucceedsWithTermsAccepted() throws Exception {
        Map<String, Object> payloadWithTerms = new HashMap<>();
        payloadWithTerms.put("fullName", "Student Two");
        payloadWithTerms.put("email", "student2@example.com");
        payloadWithTerms.put("password", "Pass123!word");
        payloadWithTerms.put("acceptTerms", true);
        payloadWithTerms.put("termsVersion", "1.0");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payloadWithTerms)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("student2@example.com"));

        Optional<User> savedUser = userRepository.findByEmailIgnoreCase("student2@example.com");
        assertTrue(savedUser.isPresent());
        assertNotNull(savedUser.get().getTermsAcceptedAt());
        assertEquals("1.0", savedUser.get().getTermsVersion());
    }
}
