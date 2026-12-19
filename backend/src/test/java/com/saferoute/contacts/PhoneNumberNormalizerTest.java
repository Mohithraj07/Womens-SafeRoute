package com.saferoute.contacts;

import com.saferoute.contacts.validation.PhoneNumberNormalizer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PhoneNumberNormalizerTest {

    @Test
    void normalizesIndianAndInternationalE164Numbers() {
        assertEquals("+919876543210", PhoneNumberNormalizer.normalize("9876543210"));
        assertEquals("+919876543210", PhoneNumberNormalizer.normalize("09876543210"));
        assertEquals("+919876543210", PhoneNumberNormalizer.normalize("+91 98765-43210"));
        assertEquals("+14155552671", PhoneNumberNormalizer.normalize("+1 (415) 555-2671"));
        assertEquals("+442079460958", PhoneNumberNormalizer.normalize("+44 20 7946 0958"));
    }

    @Test
    void rejectsInvalidPhoneNumbers() {
        assertThrows(IllegalArgumentException.class, () -> PhoneNumberNormalizer.normalize("12345"));
        assertThrows(IllegalArgumentException.class, () -> PhoneNumberNormalizer.normalize("+911234567890"));
        assertThrows(IllegalArgumentException.class, () -> PhoneNumberNormalizer.normalize("+0123456789"));
    }
}
