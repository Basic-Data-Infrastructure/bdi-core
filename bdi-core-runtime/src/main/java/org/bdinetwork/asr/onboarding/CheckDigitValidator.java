package org.bdinetwork.asr.onboarding;

import org.jspecify.annotations.Nullable;

/// Mathematical check digit validation for business registers.
///
/// @implNote There is deliberately no Dutch KvK check here. The mod-11 "elfproef" holds only for numbers the national
///           Handelsregister issued from 2008 on; the pre-2008 regional dossiernummers that identify most established
///           Dutch companies fail it. Whether a KvK number is real is the KvK register's answer, not arithmetic.
public final class CheckDigitValidator {

    private CheckDigitValidator() {
    }

    /// Validates a Belgian Enterprise Number (KBO/BCE) using the modulo 97 check.
    public static boolean isValidEnterpriseNumber(@Nullable String kbo) {
        if (kbo == null) {
            return false;
        }

        var normalized = kbo.replace(".", "");
        if (!normalized.matches("[01]\\d{9}")) {
            return false;
        }

        int body = Integer.parseInt(normalized.substring(0, 8));
        int checkDigits = Integer.parseInt(normalized.substring(8));

        return checkDigits == 97 - body % 97;
    }
}
