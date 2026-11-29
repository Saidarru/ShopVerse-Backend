package com.shopverse.userservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.userservice.config.InternalKeySecurityValidator;
import com.shopverse.userservice.config.SecurityConfig;
import com.shopverse.userservice.dto.InternalUserAddressResponse;
import com.shopverse.userservice.dto.UserAddressRequest;
import com.shopverse.userservice.dto.UserAddressResponse;
import com.shopverse.userservice.entity.AddressLabel;
import com.shopverse.userservice.exception.GlobalExceptionHandler;
import com.shopverse.userservice.exception.ResourceNotFoundException;
import com.shopverse.userservice.service.UserAddressService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({UserAddressController.class, InternalUserAddressController.class})
@Import({SecurityConfig.class, GlobalExceptionHandler.class, InternalKeySecurityValidator.class})
@ActiveProfiles("test")
class UserAddressControllerTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @MockitoBean
    private UserAddressService userAddressService;

    private UserAddressResponse sampleResponse(Long id, Long userId) {
        return new UserAddressResponse(
                id,
                userId,
                AddressLabel.HOME,
                "Jane Doe",
                "+1-555-010-2000",
                "742 Evergreen Terrace",
                "Apt 4B",
                "Springfield",
                "OR",
                "97477",
                "US",
                true,
                false,
                "Jane Doe, 742 Evergreen Terrace, Apt 4B, Springfield, OR 97477, US (+1-555-010-2000)",
                LocalDateTime.now(),
                LocalDateTime.now()
        );
    }

    @Test
    @DisplayName("Unauthenticated requests to customer address book return 401")
    void unauthenticatedRequestsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/users/me/addresses")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/users/me/addresses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/users/me/addresses/1")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Authenticated ROLE_USER can create, list, update, toggle defaults, and DELETE own address")
    void customerCrudAndDeletePermittedForRoleUser() throws Exception {
        UserAddressRequest request = new UserAddressRequest(
                "HOME", "Jane Doe", "+1-555-010-2000", "742 Evergreen Terrace",
                "Apt 4B", "Springfield", "OR", "97477", "US", true, false
        );
        UserAddressResponse response = sampleResponse(101L, 42L);

        when(userAddressService.createAddress(eq(42L), any())).thenReturn(response);
        when(userAddressService.listAddresses(42L)).thenReturn(List.of(response));
        when(userAddressService.updateAddress(eq(42L), eq(101L), any())).thenReturn(response);
        when(userAddressService.setDefaultShipping(42L, 101L)).thenReturn(response);
        when(userAddressService.setDefaultBilling(42L, 101L)).thenReturn(response);
        doNothing().when(userAddressService).deleteAddress(42L, 101L);

        mockMvc.perform(post("/api/v1/users/me/addresses")
                        .with(jwt().jwt(j -> j.subject("42")).authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(101))
                .andExpect(jsonPath("$.defaultShipping").value(true));

        mockMvc.perform(get("/api/v1/users/me/addresses")
                        .with(jwt().jwt(j -> j.subject("42")).authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(101));

        mockMvc.perform(put("/api/v1/users/me/addresses/101")
                        .with(jwt().jwt(j -> j.subject("42")).authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/users/me/addresses/101/default-shipping")
                        .with(jwt().jwt(j -> j.subject("42")).authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/users/me/addresses/101/default-billing")
                        .with(jwt().jwt(j -> j.subject("42")).authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/v1/users/me/addresses/101")
                        .with(jwt().jwt(j -> j.subject("42")).authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("Invalid payload fields (blank street, invalid country code, invalid label) return 400 ProblemDetail")
    void invalidPayloadReturns400() throws Exception {
        String invalidJson = """
                {
                  "label": "MOONBASE",
                  "recipientName": "",
                  "phone": "bad",
                  "line1": "",
                  "city": "Springfield",
                  "state": "OR",
                  "postalCode": "97477",
                  "countryCode": "USA"
                }
                """;

        mockMvc.perform(post("/api/v1/users/me/addresses")
                        .with(jwt().jwt(j -> j.subject("42")).authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.errors.label").exists())
                .andExpect(jsonPath("$.errors.countryCode").exists());
    }

    @Test
    @DisplayName("Cross-user or missing address lookup returns 404 ProblemDetail")
    void crossUserReturns404() throws Exception {
        when(userAddressService.getAddress(99L, 101L))
                .thenThrow(new ResourceNotFoundException("Address not found with ID: 101"));

        mockMvc.perform(get("/api/v1/users/me/addresses/101")
                        .with(jwt().jwt(j -> j.subject("99")).authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("Internal address lookup enforces X-Internal-Service-Key and rejects invalid keys with 403")
    void internalEndpointRequiresValidServiceKey() throws Exception {
        mockMvc.perform(get("/api/v1/internal/users/42/addresses/101"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/internal/users/42/addresses/101")
                        .header("X-Internal-Service-Key", "wrong-key"))
                .andExpect(status().isForbidden());

        InternalUserAddressResponse internalResp = new InternalUserAddressResponse(
                101L, 42L, AddressLabel.HOME, "Jane Doe", "+1-555-010-2000",
                "742 Evergreen Terrace", null, "Springfield", "OR", "97477", "US",
                true, false, "Jane Doe, 742 Evergreen Terrace, Springfield, OR 97477, US (+1-555-010-2000)"
        );
        when(userAddressService.getAddressForInternalCheckout(42L, 101L)).thenReturn(internalResp);

        mockMvc.perform(get("/api/v1/internal/users/42/addresses/101")
                        .header("X-Internal-Service-Key", "ShopVerseInternalServiceSecretKey12345!"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(101))
                .andExpect(jsonPath("$.userId").value(42));
    }
}
