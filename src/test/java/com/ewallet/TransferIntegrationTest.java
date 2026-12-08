package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.JsonNode;

class TransferIntegrationTest extends MoneyTestSupport {

    @Test
    void movesMoneyAndTellsTheSenderOnlyAboutTheirOwnWallet() {
        TestUser sender = newUser();
        TestUser recipient = newUser();
        topUp(sender, newKey(), 1000);

        // Usernames match in any case
        var response = transfer(sender, recipient.username().toUpperCase(Locale.ROOT), newKey(), 400);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = response.getBody();
        assertThat(body.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("transactionId", "reference", "status", "amount", "balanceAfter");
        assertThat(body.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(body.get("amount").asText()).isEqualTo("400");
        assertThat(body.get("balanceAfter").asText()).isEqualTo("600");
        assertBalanceMatchesLedger(sender, 600);
        assertBalanceMatchesLedger(recipient, 400);
    }
}
