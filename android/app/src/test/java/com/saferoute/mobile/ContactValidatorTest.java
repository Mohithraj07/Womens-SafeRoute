package com.saferoute.mobile;

import com.saferoute.mobile.contacts.ContactValidator;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ContactValidatorTest {

    @Test
    public void acceptsIndianAndInternationalE164Phones() {
        assertTrue(ContactValidator.isValidPhone("9876543210"));
        assertTrue(ContactValidator.isValidPhone("09876543210"));
        assertTrue(ContactValidator.isValidPhone("+91 98765-43210"));
        assertTrue(ContactValidator.isValidPhone("+1 (415) 555-2671"));
        assertTrue(ContactValidator.isValidPhone("+442079460958"));
        assertFalse(ContactValidator.isValidPhone("12345"));
        assertFalse(ContactValidator.isValidPhone("+911234567890"));
    }

    @Test
    public void requiresEmailWhenPreferredChannelIsEmail() {
        assertNotNull(ContactValidator.validateContact(
                "Meera Sharma", "PARENT", "+919876543210", "", "EMAIL"));
        assertNull(ContactValidator.validateContact(
                "Meera Sharma", "PARENT", "+919876543210", "meera@example.com", "EMAIL"));
    }

    @Test
    public void validatesSixDigitOtp() {
        assertNull(ContactValidator.validateOtp("123456"));
        assertNotNull(ContactValidator.validateOtp("12345"));
    }
}
