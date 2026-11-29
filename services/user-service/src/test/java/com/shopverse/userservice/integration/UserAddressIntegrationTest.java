package com.shopverse.userservice.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.userservice.dto.LoginRequest;
import com.shopverse.userservice.dto.UserAddressRequest;
import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.User;
import com.shopverse.userservice.entity.UserAddress;
import com.shopverse.userservice.entity.UserStatus;
import com.shopverse.userservice.repository.RefreshTokenRepository;
import com.shopverse.userservice.repository.UserAddressRepository;
import com.shopverse.userservice.repository.UserRepository;
import com.shopverse.userservice.service.UserAddressService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserAddressIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserAddressRepository addressRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private UserAddressService addressService;

    @AfterEach
    void tearDown() {
        addressRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    private User seedUser(String name, String email, String phone) {
        return userRepository.save(new User(
                null, name, email, phone, passwordEncoder.encode("StrongPass123!"),
                Role.USER, UserStatus.ACTIVE, "test", null, null
        ));
    }

    private String loginAndGetToken(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(email, "StrongPass123!"))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("accessToken").asText();
    }

    @Test
    @DisplayName("Full E2E Address Book CRUD, default uniqueness, cross-user IDOR 404, explicit deletion, and internal key resolution")
    void fullAddressBookLifecycleAndIsolation() throws Exception {
        User alice = seedUser("Alice Owner", "alice.addr@shopverse.com", "+15551110001");
        User bob = seedUser("Bob Other", "bob.addr@shopverse.com", "+15551110002");

        String aliceToken = loginAndGetToken("alice.addr@shopverse.com");
        String bobToken = loginAndGetToken("bob.addr@shopverse.com");

        // 1. Create Home address (default shipping + default billing)
        UserAddressRequest homeReq = new UserAddressRequest(
                "HOME", "Alice Owner", "+1-555-111-0001", "742 Evergreen Terrace",
                "Apt 2A", "Springfield", "OR", "97477", "US", true, true
        );
        MvcResult homeRes = mockMvc.perform(post("/api/v1/users/me/addresses")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(homeReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.defaultShipping").value(true))
                .andExpect(jsonPath("$.defaultBilling").value(true))
                .andReturn();
        long homeId = objectMapper.readTree(homeRes.getResponse().getContentAsString()).get("id").asLong();

        // 2. Create Work address as new default shipping -> Home must lose defaultShipping, keep defaultBilling
        UserAddressRequest workReq = new UserAddressRequest(
                "WORK", "Alice Office", "+1-555-111-0099", "500 Tech Pkwy",
                "Floor 8", "Portland", "OR", "97201", "US", true, false
        );
        MvcResult workRes = mockMvc.perform(post("/api/v1/users/me/addresses")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(workReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.defaultShipping").value(true))
                .andExpect(jsonPath("$.defaultBilling").value(false))
                .andReturn();
        long workId = objectMapper.readTree(workRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(get("/api/v1/users/me/addresses/" + homeId)
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultShipping").value(false))
                .andExpect(jsonPath("$.defaultBilling").value(true));

        // 3. PATCH Work as default billing -> Home loses defaultBilling
        mockMvc.perform(patch("/api/v1/users/me/addresses/" + workId + "/default-billing")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultShipping").value(true))
                .andExpect(jsonPath("$.defaultBilling").value(true));

        // 4. PUT Work update keeps ownership cleanly
        UserAddressRequest updatedWork = new UserAddressRequest(
                "WORK", "Alice HQ", "+1-555-111-0099", "501 Tech Pkwy",
                null, "Portland", "OR", "97201", "US", true, true
        );
        mockMvc.perform(put("/api/v1/users/me/addresses/" + workId)
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updatedWork)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.line1").value("501 Tech Pkwy"));

        // 5. Cross-user IDOR isolation: Bob must get 404 on GET/PUT/PATCH/DELETE and internal key mismatch
        mockMvc.perform(get("/api/v1/users/me/addresses/" + workId)
                        .header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/v1/users/me/addresses/" + workId + "/default-shipping")
                        .header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/users/me/addresses/" + workId)
                        .header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isNotFound());

        // 6. Internal endpoint enforces secret key & ownership
        mockMvc.perform(get("/api/v1/internal/users/" + bob.getId() + "/addresses/" + workId)
                        .header("X-Internal-Service-Key", "ShopVerseInternalServiceSecretKey12345!"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/internal/users/" + alice.getId() + "/addresses/" + workId)
                        .header("X-Internal-Service-Key", "wrong-key"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/internal/users/" + alice.getId() + "/addresses/" + workId)
                        .header("X-Internal-Service-Key", "ShopVerseInternalServiceSecretKey12345!"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.formattedAddress").value(org.hamcrest.Matchers.containsString("501 Tech Pkwy")));

        // 7. Delete default Work address -> succeeds 204; Home remains non-default (no silent promotion)
        mockMvc.perform(delete("/api/v1/users/me/addresses/" + workId)
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isNoContent());

        List<UserAddress> remaining = addressRepository.findByUserIdOrderByDefaultShippingDescDefaultBillingDescUpdatedAtDescIdDesc(alice.getId());
        assertThat(remaining).hasSize(1);
        assertThat(remaining.getFirst().getId()).isEqualTo(homeId);
        assertThat(remaining.getFirst().isDefaultShipping()).isFalse();
        assertThat(remaining.getFirst().isDefaultBilling()).isFalse();
    }

    @Test
    @DisplayName("Concurrent default-shipping toggles for same user leave strictly one default address")
    void concurrentDefaultToggleLeavesSingleDefault() throws Exception {
        User alice = seedUser("Alice Concurrent", "alice.concurrent@shopverse.com", "+15552220001");

        long a1 = addressService.createAddress(alice.getId(), new UserAddressRequest(
                "HOME", "Alice", "+15552220001", "111 First St", null, "Austin", "TX", "78701", "US", true, false
        )).id();
        long a2 = addressService.createAddress(alice.getId(), new UserAddressRequest(
                "WORK", "Alice", "+15552220001", "222 Second St", null, "Austin", "TX", "78702", "US", false, false
        )).id();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Callable<Void>> tasks = List.of(
                () -> {
                    startGate.await();
                    addressService.setDefaultShipping(alice.getId(), a1);
                    return null;
                },
                () -> {
                    startGate.await();
                    addressService.setDefaultShipping(alice.getId(), a2);
                    return null;
                }
        );

        List<Future<Void>> futures = new ArrayList<>();
        for (Callable<Void> task : tasks) {
            futures.add(pool.submit(task));
        }
        startGate.countDown();
        for (Future<Void> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        pool.shutdown();
        pool.awaitTermination(5, TimeUnit.SECONDS);

        long defaultShippingCount = addressRepository
                .findByUserIdOrderByDefaultShippingDescDefaultBillingDescUpdatedAtDescIdDesc(alice.getId())
                .stream()
                .filter(UserAddress::isDefaultShipping)
                .count();
        assertThat(defaultShippingCount).isEqualTo(1);
    }
}
