package com.saferoute.common;

import com.saferoute.auth.service.JwtAuthenticationFilter;
import com.saferoute.auth.service.JwtService;
import com.saferoute.auth.service.RecipientJwtAuthenticationFilter;
import com.saferoute.common.config.RestAccessDeniedHandler;
import com.saferoute.common.config.RestAuthenticationEntryPoint;
import com.saferoute.common.config.SecurityConfig;
import com.saferoute.common.controller.HealthController;
import com.saferoute.contacts.repository.EmergencyContactRepository;
import com.saferoute.location.repository.LocationShareRepository;
import com.saferoute.location.repository.RecipientAccessSessionRepository;
import com.saferoute.users.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(HealthController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, RecipientJwtAuthenticationFilter.class, RestAuthenticationEntryPoint.class, RestAccessDeniedHandler.class})
class HealthControllerTest {

    @Autowired
    private MockMvc mockMvc;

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
    void healthEndpointReturnsUpStatus() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("UP"))
                .andExpect(jsonPath("$.data.service").value("womens-saferoute-backend"));
    }
}
