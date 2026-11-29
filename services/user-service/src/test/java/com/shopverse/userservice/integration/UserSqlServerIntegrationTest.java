package com.shopverse.userservice.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.userservice.dto.UserRegistrationRequest;
import com.shopverse.userservice.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties", properties = {
        "spring.datasource.url=${SHOPVERSE_DB_URL}",
        "spring.datasource.driver-class-name=com.microsoft.sqlserver.jdbc.SQLServerDriver",
        "spring.datasource.username=${SHOPVERSE_DB_USERNAME:}",
        "spring.datasource.password=${SHOPVERSE_DB_PASSWORD:}"
})
@EnabledIfEnvironmentVariable(named = "SHOPVERSE_DB_URL", matches = ".+",
        disabledReason = "Real SQL Server integration tests require SHOPVERSE_DB_URL environment variable to be configured")
class UserSqlServerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @AfterEach
    void tearDown() {
        if (userRepository != null) {
            userRepository.findByEmail("sqlserver.test@example.com")
                    .ifPresent(userRepository::delete);
        }
    }

    @Test
    @DisplayName("Verify Flyway migrations, Hibernate validation, and user registration against real SQL Server")
    void testRegistrationAgainstRealSqlServer() throws Exception {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "SQL Server User",
                "sqlserver.test@example.com",
                "+1-555-0999"
        );

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value("sqlserver.test@example.com"))
                .andExpect(jsonPath("$.phone").value("+1-555-0999"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.modifiedBy").value("SYSTEM"));

        mockMvc.perform(get("/api/v1/users/email/sqlserver.test@example.com")
                        .with(user("sqlserver.test@example.com").roles("USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("sqlserver.test@example.com"));
    }
}
