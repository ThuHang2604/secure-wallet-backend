package com.ewallet.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.ewallet.entity.Wallet;

public interface WalletRepository extends JpaRepository<Wallet, Long> {

    List<Wallet> findByUserEmail(String email);

    Optional<Wallet> findByPublicIdAndUserEmail(UUID publicId, String email);
}
