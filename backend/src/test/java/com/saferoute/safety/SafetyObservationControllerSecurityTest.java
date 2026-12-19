package com.saferoute.safety;

import com.saferoute.auth.service.JwtAuthenticationFilter;
import com.saferoute.auth.service.JwtService;
import com.saferoute.auth.service.RateLimitService;
import com.saferoute.auth.service.RecipientJwtAuthenticationFilter;
import com.saferoute.common.config.RestAccessDeniedHandler;
import com.saferoute.common.config.RestAuthenticationEntryPoint;
import com.saferoute.common.config.SecurityConfig;
import com.saferoute.common.exception.GlobalExceptionHandler;
import com.saferoute.contacts.repository.EmergencyContactRepository;
import com.saferoute.location.repository.LocationShareRepository;
import com.saferoute.location.repository.RecipientAccessSessionRepository;
import com.saferoute.safety.controller.SafetyObservationController;
import com.saferoute.safety.service.LocalOsmPbfSafetyImporter;
import com.saferoute.safety.service.SafetyObservationService;
import com.saferoute.users.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SafetyObservationController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        RecipientJwtAuthenticationFilter.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        RateLimitService.class
})
class SafetyObservationControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SafetyObservationService observationService;

    @MockitoBean
    private LocalOsmPbfSafetyImporter pbfImporter;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private RecipientAccessSessionRepository recipientAccessSessionRepository;

    @MockitoBean
    private LocationShareRepository locationShareRepository;

    @MockitoBean
    private EmergencyContactRepository emergencyContactRepository;

    @Test
    void nonAdminCannotTriggerOsmIngestion() throws Exception {
        var userAuth = new UsernamePasswordAuthenticationToken(
                UUID.randomUUID(), null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        mockMvc.perform(post("/api/v1/safety/observations/ingest/osm")
                        .with(authentication(userAuth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"south\":12.97,\"west\":77.59,\"north\":12.98,\"east\":77.60}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/safety/observations/ingest/pbf")
                        .with(authentication(userAuth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanTriggerOsmIngestion() throws Exception {
        UUID adminId = UUID.randomUUID();
        var adminAuth = new UsernamePasswordAuthenticationToken(
                adminId, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        when(observationService.ingestFromOsmOverpass(adminId, 12.97, 77.59, 12.98, 77.60))
                .thenReturn(List.of());

        mockMvc.perform(post("/api/v1/safety/observations/ingest/osm")
                        .with(authentication(adminAuth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"south\":12.97,\"west\":77.59,\"north\":12.98,\"east\":77.60}"))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/safety/observations/ingest/pbf")
                        .with(authentication(adminAuth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isAccepted());
    }
}
