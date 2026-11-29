package com.shopverse.userservice.repository;

import com.shopverse.userservice.entity.UserAddress;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserAddressRepository extends JpaRepository<UserAddress, Long> {

    List<UserAddress> findByUserIdOrderByDefaultShippingDescDefaultBillingDescUpdatedAtDescIdDesc(Long userId);

    Optional<UserAddress> findByIdAndUserId(Long id, Long userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE UserAddress a SET a.defaultShipping = false, a.updatedAt = CURRENT_TIMESTAMP " +
            "WHERE a.user.id = :userId AND a.defaultShipping = true")
    int clearDefaultShippingForUser(@Param("userId") Long userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE UserAddress a SET a.defaultBilling = false, a.updatedAt = CURRENT_TIMESTAMP " +
            "WHERE a.user.id = :userId AND a.defaultBilling = true")
    int clearDefaultBillingForUser(@Param("userId") Long userId);
}
