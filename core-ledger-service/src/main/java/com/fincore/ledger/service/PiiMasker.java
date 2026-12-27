package com.fincore.ledger.service;

/**
 * Masks sensitive regulatory PII before persistence or logging.
 * WHY IN A BANK: PCI-DSS / RBI / GDPR rules forbid storing or printing raw government IDs in plain logs.
 */
public final class PiiMasker {

    private PiiMasker() {
    }

    public static String maskPan(String pan) {
        if (pan == null || pan.length() < 6) {
            return "****";
        }
        String trimmed = pan.trim().toUpperCase();
        return trimmed.substring(0, 4) + "****" + trimmed.substring(trimmed.length() - 2);
    }

    public static String maskEmail(String email) {
        if (email == null || !email.contains("@")) {
            return "***";
        }
        int atIdx = email.indexOf('@');
        if (atIdx <= 2) {
            return "**" + email.substring(atIdx);
        }
        return email.substring(0, 2) + "***" + email.substring(atIdx);
    }
}
