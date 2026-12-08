package com.ewallet.service;

import java.util.List;
import java.util.UUID;

import com.ewallet.dto.wallet.WalletResponse;

public interface WalletService {

    List<WalletResponse> getWallets(String ownerEmail);

    /** Throws NotFoundException if there is no such wallet or it belongs to someone else. */
    WalletResponse getWallet(UUID publicId, String ownerEmail);
}
