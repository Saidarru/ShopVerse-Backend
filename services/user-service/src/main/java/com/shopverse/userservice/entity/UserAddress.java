package com.shopverse.userservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Persistent customer delivery and billing address book entry owned by a user.
 */
@Entity
@Table(name = "user_addresses")
public class UserAddress extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(name = "user_id", insertable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "label", nullable = false, length = 20)
    private AddressLabel label;

    @Column(name = "recipient_name", nullable = false, length = 120)
    private String recipientName;

    @Column(name = "phone", nullable = false, length = 25)
    private String phone;

    @Column(name = "line1", nullable = false, length = 200)
    private String line1;

    @Column(name = "line2", length = 200)
    private String line2;

    @Column(name = "city", nullable = false, length = 100)
    private String city;

    @Column(name = "state", nullable = false, length = 100)
    private String state;

    @Column(name = "postal_code", nullable = false, length = 30)
    private String postalCode;

    @Column(name = "country_code", nullable = false, length = 2)
    private String countryCode;

    @Column(name = "is_default_shipping", nullable = false)
    private boolean defaultShipping;

    @Column(name = "is_default_billing", nullable = false)
    private boolean defaultBilling;

    protected UserAddress() {
        super();
    }

    public static UserAddress create(
            User user,
            AddressLabel label,
            String recipientName,
            String phone,
            String line1,
            String line2,
            String city,
            String state,
            String postalCode,
            String countryCode,
            boolean defaultShipping,
            boolean defaultBilling) {
        UserAddress address = new UserAddress();
        address.user = user;
        address.userId = user.getId();
        address.label = label;
        address.recipientName = recipientName;
        address.phone = phone;
        address.line1 = line1;
        address.line2 = line2;
        address.city = city;
        address.state = state;
        address.postalCode = postalCode;
        address.countryCode = countryCode;
        address.defaultShipping = defaultShipping;
        address.defaultBilling = defaultBilling;
        return address;
    }

    public void updateDetails(
            AddressLabel label,
            String recipientName,
            String phone,
            String line1,
            String line2,
            String city,
            String state,
            String postalCode,
            String countryCode,
            boolean defaultShipping,
            boolean defaultBilling) {
        this.label = label;
        this.recipientName = recipientName;
        this.phone = phone;
        this.line1 = line1;
        this.line2 = line2;
        this.city = city;
        this.state = state;
        this.postalCode = postalCode;
        this.countryCode = countryCode;
        this.defaultShipping = defaultShipping;
        this.defaultBilling = defaultBilling;
    }

    public Long resolveUserId() {
        if (userId != null) {
            return userId;
        }
        return user != null ? user.getId() : null;
    }

    /**
     * Produces a deterministic single-line display summary capped cleanly for downstream 500-char order columns.
     */
    public String toFormattedSingleLine() {
        StringBuilder sb = new StringBuilder();
        sb.append(recipientName).append(", ").append(line1);
        if (line2 != null && !line2.isBlank()) {
            sb.append(", ").append(line2);
        }
        sb.append(", ").append(city)
                .append(", ").append(state)
                .append(" ").append(postalCode)
                .append(", ").append(countryCode)
                .append(" (").append(phone).append(")");
        String formatted = sb.toString().trim();
        return formatted.length() <= 500 ? formatted : formatted.substring(0, 500);
    }

    public User getUser() {
        return user;
    }

    public Long getUserId() {
        return resolveUserId();
    }

    public AddressLabel getLabel() {
        return label;
    }

    public String getRecipientName() {
        return recipientName;
    }

    public String getPhone() {
        return phone;
    }

    public String getLine1() {
        return line1;
    }

    public String getLine2() {
        return line2;
    }

    public String getCity() {
        return city;
    }

    public String getState() {
        return state;
    }

    public String getPostalCode() {
        return postalCode;
    }

    public String getCountryCode() {
        return countryCode;
    }

    public boolean isDefaultShipping() {
        return defaultShipping;
    }

    public void setDefaultShipping(boolean defaultShipping) {
        this.defaultShipping = defaultShipping;
    }

    public boolean isDefaultBilling() {
        return defaultBilling;
    }

    public void setDefaultBilling(boolean defaultBilling) {
        this.defaultBilling = defaultBilling;
    }

    @Override
    public String toString() {
        return "UserAddress{" +
                "id=" + getId() +
                ", userId=" + resolveUserId() +
                ", label=" + label +
                ", countryCode='" + countryCode + '\'' +
                ", defaultShipping=" + defaultShipping +
                ", defaultBilling=" + defaultBilling +
                '}';
    }
}
