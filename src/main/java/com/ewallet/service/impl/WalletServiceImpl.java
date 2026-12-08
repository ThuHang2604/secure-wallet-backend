package com.ewallet.service.impl;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.ewallet.dto.wallet.WalletResponse;
import com.ewallet.exception.NotFoundException;
import com.ewallet.repository.WalletRepository;
import com.ewallet.service.WalletService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class WalletServiceImpl implements WalletService {
    private final WalletRepository walletRepository;

    @Override
    public List<WalletResponse> getWallets(String ownerEmail) {
        return walletRepository.findByUserEmail(ownerEmail).stream()
                .map(WalletResponse::from)
                .toList();
    }

    @Override
    public WalletResponse getWallet(UUID publicId, String ownerEmail) {
        // The owner is part of the lookup, so someone else's wallet is the same as a missing one
        return walletRepository.findByPublicIdAndUserEmail(publicId, ownerEmail)
                .map(WalletResponse::from)
                .orElseThrow(() -> new NotFoundException("Wallet not found"));
    }
}
