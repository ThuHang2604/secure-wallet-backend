package com.ewallet.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.ewallet.entity.Wallet;

public interface WalletRepository extends JpaRepository<Wallet, Long> {
}
