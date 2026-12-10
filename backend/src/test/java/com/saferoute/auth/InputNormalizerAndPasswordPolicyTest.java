package com.saferoute.auth;

import com.saferoute.auth.validation.InputNormalizer;
import com.saferoute.auth.validation.PasswordPolicyValidator;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class InputNormalizerAndPasswordPolicyTest {

    @Test
    void normalizesEmailAndIndianMobileNumbers() {
        assertEquals("ananya@example.com", InputNormalizer.normalizeEmail("  Ananya@Example.COM "));
        assertEquals("+919876543210", InputNormalizer.normalizeIndianMobile("9876543210"));
        assertEquals("+919876543210", InputNormalizer.normalizeIndianMobile("09876-543210"));
        assertEquals("+919876543210", InputNormalizer.normalizeIndianMobile("+91 98765 43210"));
    }

    @Test
    void rejectsInvalidIndianMobileNumber() {
        assertThrows(IllegalArgumentException.class, () -> InputNormalizer.normalizeIndianMobile("1234567890"));
    }

    @Test
    void enforcesPasswordPolicy() {
        assertDoesNotThrow(() -> PasswordPolicyValidator.validate("StrongPass@1"));
        assertThrows(IllegalArgumentException.class, () -> PasswordPolicyValidator.validate("weak"));
        assertThrows(IllegalArgumentException.class, () -> PasswordPolicyValidator.validate("nouppercase@1"));
        assertThrows(IllegalArgumentException.class, () -> PasswordPolicyValidator.validate("NoSpecialChar1"));
    }
}
