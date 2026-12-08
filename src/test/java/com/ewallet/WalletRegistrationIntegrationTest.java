package com.ewallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.ewallet.entity.Wallet;
import com.ewallet.repository.UserRepository;
import com.ewallet.repository.WalletRepository;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
class WalletRegistrationIntegrationTest {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoSpyBean
    private UserRepository users;

    @MockitoSpyBean
    private WalletRepository wallets;

    @Test
    void registrationCreatesExactlyOneEmptyActiveVndWallet() {
        assertThat(register("rosa", "rosa@example.com").getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(walletsOf("rosa")).containsExactly("VND 0.00 ACTIVE 0");
    }

    @Test
    void noUserIsLeftBehindWhenTheWalletCannotBeCreated() {
        doThrow(new IllegalStateException("wallet insert failed")).when(wallets).save(any(Wallet.class));

        assertThat(register("sam", "sam@example.com").getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);

        assertThat(users.findByEmail("sam@example.com")).isEmpty();
    }

    @Test
    void duplicateThatSlipsPastTheFirstCheckIsStillAConflict() {
        register("tara", "tara@example.com");
        // As if a concurrent request inserted the email between the check and the insert
        doReturn(false, true).when(users).existsByEmail("tara@example.com");

        var response = register("tara2", "tara@example.com");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(walletsOf("tara2")).isEmpty();
    }

    private ResponseEntity<String> register(String username, String email) {
        return rest.postForEntity("/api/auth/register",
                Map.of("username", username, "email", email, "password", "integration-test-pw"), String.class);
    }

    private List<String> walletsOf(String username) {
        return jdbc.queryForList("SELECT w.currency || ' ' || w.balance || ' ' || w.status || ' ' || w.version "
                + "FROM wallets w JOIN users u ON u.id = w.user_id WHERE u.username = ?", String.class, username);
    }
}
