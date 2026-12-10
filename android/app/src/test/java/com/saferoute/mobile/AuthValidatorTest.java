package com.saferoute.mobile;

import com.saferoute.mobile.auth.AuthValidator;
import org.junit.Test;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class AuthValidatorTest {

    @Test
    public void validRegistrationPasses() {
        String err = AuthValidator.validateRegistration(
                "Ananya Sharma", "ananya@example.com", "+919876543210",
                "StrongPass@1", "StrongPass@1", true);
        assertNull(err);
    }

    @Test
    public void mismatchedPasswordFails() {
        String err = AuthValidator.validateRegistration(
                "Ananya Sharma", "ananya@example.com", "+919876543210",
                "StrongPass@1", "Different@1", true);
        assertNotNull(err);
    }

    @Test
    public void weakPasswordFailsBackendAlignedPolicy() {
        assertNotNull(AuthValidator.validatePassword("weakpass"));
        assertNotNull(AuthValidator.validatePassword("nouppercase@1"));
        assertNotNull(AuthValidator.validatePassword("NoSpecialChar1"));
        assertNull(AuthValidator.validatePassword("StrongPass@1"));
    }

    @Test
    public void otpValidationRequiresSixDigits() {
        assertNull(AuthValidator.validateOtp("123456"));
        assertNotNull(AuthValidator.validateOtp("12345"));
    }
}
