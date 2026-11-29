package com.shopverse.userservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * User entity representing registered customers and system actors.
 * Contains only: id, name, email, phone, role, status, created_at, updated_at, modified_by.
 */
@Entity
@Table(name = "users")
public class User extends BaseEntity {

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "email", nullable = false, unique = true, length = 255)
    private String email;

    @Column(name = "phone", unique = true, length = 20)
    private String phone;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 50)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private UserStatus status;

    @Column(name = "modified_by", nullable = false, length = 100)
    private String modifiedBy;

    protected User() {
        super();
    }

    public User(Long id, String name, String email, String phone, String passwordHash, Role role, UserStatus status, String modifiedBy, LocalDateTime createdAt, LocalDateTime updatedAt) {
        super(id, createdAt, updatedAt);
        this.name = name;
        this.email = email;
        this.phone = phone;
        this.passwordHash = passwordHash != null ? passwordHash : "$2a$12$eACCYoNOHEqgkZddBx2guOGW3PnOBgtG3DwUzwhie3GQ27.AYXOeG";
        this.role = role != null ? role : Role.USER;
        this.status = status != null ? status : UserStatus.ACTIVE;
        this.modifiedBy = modifiedBy != null ? modifiedBy : "system";
    }

    public User(Long id, String name, String email, String phone, Role role, UserStatus status, String modifiedBy, LocalDateTime createdAt, LocalDateTime updatedAt) {
        this(id, name, email, phone, "$2a$12$eACCYoNOHEqgkZddBx2guOGW3PnOBgtG3DwUzwhie3GQ27.AYXOeG", role, status, modifiedBy, createdAt, updatedAt);
    }

    public static User createNew(String name, String email, String phone, String passwordHash, String modifiedBy) {
        LocalDateTime now = LocalDateTime.now();
        return new User(null, name, email, phone, passwordHash, Role.USER, UserStatus.ACTIVE, modifiedBy != null ? modifiedBy : "self-registration", now, now);
    }

    public static User createAdmin(String name, String email, String phone, String passwordHash, String modifiedBy) {
        LocalDateTime now = LocalDateTime.now();
        return new User(null, name, email, phone, passwordHash, Role.ADMIN, UserStatus.ACTIVE, modifiedBy != null ? modifiedBy : "INITIAL-PROVISIONING", now, now);
    }

    public static User createNew(String name, String email, String phone, String modifiedBy) {
        return createNew(name, email, phone, "$2a$12$eACCYoNOHEqgkZddBx2guOGW3PnOBgtG3DwUzwhie3GQ27.AYXOeG", modifiedBy);
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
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

    public String getModifiedBy() {
        return modifiedBy;
    }

    public void setModifiedBy(String modifiedBy) {
        this.modifiedBy = modifiedBy;
    }

    @PrePersist
    protected void onUserCreate() {
        if (this.role == null) {
            this.role = Role.USER;
        }
        if (this.status == null) {
            this.status = UserStatus.ACTIVE;
        }
        if (this.modifiedBy == null) {
            this.modifiedBy = "system";
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        User user = (User) o;
        return Objects.equals(getId(), user.getId()) && Objects.equals(email, user.email);
    }

    @Override
    public int hashCode() {
        return Objects.hash(getId(), email);
    }

    @Override
    public String toString() {
        return "User{" +
                "id=" + getId() +
                ", name='" + name + '\'' +
                ", email='" + email + '\'' +
                ", phone='" + phone + '\'' +
                ", role=" + role +
                ", status=" + status +
                ", modifiedBy='" + modifiedBy + '\'' +
                '}';
    }
}
