package com.saferoute.geocoding;

import com.saferoute.auth.service.JwtAuthenticationFilter;
import com.saferoute.auth.service.JwtService;
import com.saferoute.auth.service.RateLimitService;
import com.saferoute.auth.service.RecipientJwtAuthenticationFilter;
import com.saferoute.common.config.RestAccessDeniedHandler;
import com.saferoute.common.config.RestAuthenticationEntryPoint;
import com.saferoute.common.config.SecurityConfig;
import com.saferoute.common.exception.GlobalExceptionHandler;
import com.saferoute.common.exception.ServiceUnavailableException;
import com.saferoute.contacts.repository.EmergencyContactRepository;
import com.saferoute.geocoding.controller.GeocodingController;
import com.saferoute.geocoding.dto.GeocodingPlaceDto;
import com.saferoute.geocoding.service.NominatimGeocodingService;
import com.saferoute.location.repository.LocationShareRepository;
import com.saferoute.location.repository.RecipientAccessSessionRepository;
import com.saferoute.users.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(GeocodingController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        RecipientJwtAuthenticationFilter.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        RateLimitService.class
})
class GeocodingControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private NominatimGeocodingService geocodingService;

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
    void rejectsUnauthenticatedGeocodingRequests() throws Exception {
        mockMvc.perform(get("/api/v1/geocoding/search").param("q", "Bengaluru"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/geocoding/reverse").param("lat", "12.9716").param("lng", "77.5946"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "user-ratelimit-test")
    void enforcesPerUserRateLimitOf30RequestsPerMinute() throws Exception {
        when(geocodingService.search("Indiranagar", 5)).thenReturn(List.of(
                new GeocodingPlaceDto(
                        "Indiranagar, Bengaluru, India",
                        "Indiranagar, Bengaluru",
                        12.9784, 77.6408, "place", "suburb", "in",
                        NominatimGeocodingService.ATTRIBUTION)
        ));

        for (int i = 0; i < 30; i++) {
            mockMvc.perform(get("/api/v1/geocoding/search").param("q", "Indiranagar"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true));
        }

        mockMvc.perform(get("/api/v1/geocoding/search").param("q", "Indiranagar"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    @WithMockUser(username = "user-validation-test")
    void returnsBadRequestOnInvalidInputAndServiceUnavailableOnProviderFailure() throws Exception {
        when(geocodingService.search("a", 5))
                .thenThrow(new IllegalArgumentException("Search query must be at least 2 characters"));
        when(geocodingService.reverse(95.0, 77.5))
                .thenThrow(new IllegalArgumentException("Valid latitude and longitude are required"));
        when(geocodingService.search("Koramangala", 5))
                .thenThrow(new ServiceUnavailableException("Geocoding service is temporarily unavailable"));

        mockMvc.perform(get("/api/v1/geocoding/search").param("q", "a"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(get("/api/v1/geocoding/reverse").param("lat", "95.0").param("lng", "77.5"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(get("/api/v1/geocoding/search").param("q", "Koramangala"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false));
    }
}
