package com.saferoute.contacts.dto;

import com.saferoute.contacts.entity.InvitationAction;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record RespondInvitationRequest(
        @NotBlank(message = "Invitation token is required")
        String token,

        @NotNull(message = "Action is required")
        InvitationAction action
) {
}
