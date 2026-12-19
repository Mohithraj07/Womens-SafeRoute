package com.saferoute.contacts.dto;

import com.saferoute.contacts.entity.NotificationChannel;
import com.saferoute.contacts.entity.PriorityTier;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateContactRequest(
        @NotBlank(message = "Full name is required")
        @Size(min = 2, max = 150, message = "Full name must be between 2 and 150 characters")
        String fullName,

        @NotBlank(message = "Relationship is required")
        @Size(min = 2, max = 50, message = "Relationship must be between 2 and 50 characters")
        String relationship,

        @NotBlank(message = "Phone number is required")
        @Size(max = 32, message = "Phone number is too long")
        String phoneNumber,

        @Email(message = "Invalid email format")
        @Size(max = 255, message = "Email is too long")
        String email,

        @NotNull(message = "Priority tier is required")
        PriorityTier priorityTier,

        Boolean notifyOnSos,
        Boolean notifyOnJourney,
        Boolean notifyOnMissedCheckin,
        NotificationChannel preferredChannel
) {
}
