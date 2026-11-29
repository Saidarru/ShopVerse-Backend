package com.shopverse.userservice.service;

import com.shopverse.userservice.dto.InternalUserAddressResponse;
import com.shopverse.userservice.dto.UserAddressRequest;
import com.shopverse.userservice.dto.UserAddressResponse;
import com.shopverse.userservice.entity.AddressLabel;
import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.User;
import com.shopverse.userservice.entity.UserStatus;
import com.shopverse.userservice.exception.ResourceNotFoundException;
import com.shopverse.userservice.repository.UserAddressRepository;
import com.shopverse.userservice.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserAddressServiceTest {

    @Mock
    private UserAddressRepository addressRepository;

    @Mock
    private UserRepository userRepository;

    private UserAddressServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new UserAddressServiceImpl(addressRepository, userRepository);
    }

    private User mockUser(Long id) {
        return new User(id, "Jane Doe", "jane@shopverse.com", "+15550001111", "hashed",
                Role.USER, UserStatus.ACTIVE, "test", null, null);
    }

    @Test
    @DisplayName("createAddress clears previous defaults BEFORE saving when default flags are true")
    void createAddressClearsDefaultsAtomically() {
        User user = mockUser(10L);
        when(userRepository.findByIdWithLock(10L)).thenReturn(Optional.of(user));
        when(userRepository.getReferenceById(10L)).thenReturn(user);
        when(addressRepository.saveAndFlush(any())).thenAnswer(inv -> {
            com.shopverse.userservice.entity.UserAddress entity = inv.getArgument(0);
            entity.setId(101L);
            return entity;
        });

        UserAddressRequest request = new UserAddressRequest(
                " work ",
                " Jane Doe ",
                " +1-555-010-2000 ",
                " 742 Evergreen Terrace ",
                " Suite 200 ",
                " Springfield ",
                " OR ",
                " 97477 ",
                " us ",
                true,
                true
        );

        UserAddressResponse response = service.createAddress(10L, request);

        assertThat(response.id()).isEqualTo(101L);
        assertThat(response.label()).isEqualTo(AddressLabel.WORK);
        assertThat(response.countryCode()).isEqualTo("US");
        assertThat(response.defaultShipping()).isTrue();
        assertThat(response.defaultBilling()).isTrue();
        assertThat(response.formattedAddress()).contains("Jane Doe", "742 Evergreen Terrace", "Suite 200", "97477", "US");

        InOrder order = inOrder(userRepository, addressRepository);
        order.verify(userRepository).findByIdWithLock(10L);
        order.verify(addressRepository).clearDefaultShippingForUser(10L);
        order.verify(addressRepository).clearDefaultBillingForUser(10L);
        order.verify(addressRepository).saveAndFlush(any());
    }

    @Test
    @DisplayName("getAddress throws ResourceNotFoundException when address is owned by another user")
    void getAddressThrowsNotFoundForOtherUser() {
        when(addressRepository.findByIdAndUserId(55L, 20L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getAddress(20L, 55L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("55");
    }

    @Test
    @DisplayName("deleteAddress verifies ownership first and never auto-promotes another address")
    void deleteAddressDeletesWithoutAutoPromotion() {
        User user = mockUser(10L);
        com.shopverse.userservice.entity.UserAddress existing = com.shopverse.userservice.entity.UserAddress.create(
                user, AddressLabel.HOME, "Jane Doe", "+15550102000",
                "100 Main St", null, "Seattle", "WA", "98101", "US", true, true
        );
        existing.setId(5L);

        when(userRepository.findByIdWithLock(10L)).thenReturn(Optional.of(user));
        when(addressRepository.findByIdAndUserId(5L, 10L)).thenReturn(Optional.of(existing));

        service.deleteAddress(10L, 5L);

        verify(addressRepository).delete(existing);
        verify(addressRepository).flush();
        verify(addressRepository, never()).clearDefaultShippingForUser(any());
    }

    @Test
    @DisplayName("listAddresses verifies user existence and maps formatted addresses")
    void listAddressesReturnsOwnedEntries() {
        User user = mockUser(10L);
        com.shopverse.userservice.entity.UserAddress addr = com.shopverse.userservice.entity.UserAddress.create(
                user, AddressLabel.HOME, "Jane Doe", "+15550102000",
                "100 Main St", null, "Seattle", "WA", "98101", "US", true, false
        );
        addr.setId(1L);

        when(userRepository.existsById(10L)).thenReturn(true);
        when(addressRepository.findByUserIdOrderByDefaultShippingDescDefaultBillingDescUpdatedAtDescIdDesc(10L))
                .thenReturn(List.of(addr));

        List<UserAddressResponse> list = service.listAddresses(10L);
        assertThat(list).hasSize(1);
        assertThat(list.getFirst().formattedAddress()).contains("100 Main St");
    }

    @Test
    @DisplayName("getAddressForInternalCheckout enforces userId+addressId scoping")
    void internalCheckoutLookupEnforcesOwnership() {
        User user = mockUser(10L);
        com.shopverse.userservice.entity.UserAddress addr = com.shopverse.userservice.entity.UserAddress.create(
                user, AddressLabel.OTHER, "Jane Doe", "+15550102000",
                "100 Main St", null, "Seattle", "WA", "98101", "US", false, true
        );
        addr.setId(9L);

        when(addressRepository.findByIdAndUserId(9L, 10L)).thenReturn(Optional.of(addr));

        InternalUserAddressResponse internal = service.getAddressForInternalCheckout(10L, 9L);
        assertThat(internal.id()).isEqualTo(9L);
        assertThat(internal.userId()).isEqualTo(10L);
        assertThat(internal.formattedAddress()).contains("100 Main St");
    }
}
