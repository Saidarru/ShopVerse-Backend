package com.shopverse.userservice.dto;

import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "User profile and status update payload")
public class UserProfileUpdateRequest {

    @Size(min = 2, max = 100, message = "Name must be between 2 and 100 characters")
    @Schema(description = "User's full name", example = "Jane Doe Updated")
    private String name;

    @Size(max = 20, message = "Phone number cannot exceed 20 characters")
    @Pattern(regexp = "^$|^\\+?[0-9. ()-]{7,20}$", message = "Phone number must be a valid format or empty")
    @Schema(description = "User contact phone number", example = "+1-555-0199")
    private String phone;

    @Schema(description = "User role (admin authorization required to modify)", example = "USER")
    private Role role;

    @Schema(description = "Account status (admin authorization required to modify)", example = "ACTIVE")
    private UserStatus status;

    public UserProfileUpdateRequest() {
    }

    public UserProfileUpdateRequest(String name, String phone) {
        this.name = name;
        this.phone = phone;
    }

    public UserProfileUpdateRequest(String name, String phone, Role role, UserStatus status) {
        this.name = name;
        this.phone = phone;
        this.role = role;
        this.status = status;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public Role getRole() {
        return role;
    }

    public void setRole(Role role) {
        this.role = role;
    }

    public UserStatus getStatus() {
        return status;
    }

    public void setStatus(UserStatus status) {
        this.status = status;
    }
}
