package com.ewallet.dto.auth;

import java.util.Locale;

final class Emails {

    private Emails() {
    }

    /** Emails are stored and compared trimmed and lowercased. */
    static String normalize(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }
}
