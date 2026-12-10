package com.saferoute.notifications;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.notifications.service.HttpSmsGatewayAdapter;
import com.saferoute.notifications.service.SmsGatewayAdapter;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class HttpSmsGatewayAdapterTest {

    private HttpServer server;
    private int port;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        port = server.getAddress().getPort();
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private HttpSmsGatewayAdapter adapter(long readTimeoutMs) {
        return new HttpSmsGatewayAdapter(
                mapper,
                "test-http-sms",
                "http://127.0.0.1:" + port + "/send",
                "http://127.0.0.1:" + port + "/status",
                "test-sms-bearer-token",
                "SAFRTE",
                "1101999999999999999",
                "1107999999999999999",
                "Your SafeRoute code is {{otp}}.",
                true,
                1000L,
                readTimeoutMs
        );
    }

    @Test
    void sendsDltPayloadWithIdempotencyHeaderAndAcceptsValidResponse() {
        AtomicReference<String> capturedAuth = new AtomicReference<>();
        AtomicReference<String> capturedIdem = new AtomicReference<>();
        AtomicReference<String> capturedBody = new AtomicReference<>();

        server.createContext("/send", ex -> {
            capturedAuth.set(ex.getRequestHeaders().getFirst("Authorization"));
            capturedIdem.set(ex.getRequestHeaders().getFirst("Idempotency-Key"));
            capturedBody.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] resp = "{\"messageId\":\"msg-123\",\"code\":\"ACCEPTED\"}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(202, resp.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(resp); }
        });

        UUID key = UUID.randomUUID();
        SmsGatewayAdapter.SmsSendResult result = adapter(2000L).sendOtp("+919876543210", "654321", key);

        assertThat(result.outcomeType()).isEqualTo(SmsGatewayAdapter.OutcomeType.DEFINITE_ACCEPTANCE);
        assertThat(result.providerMessageId()).isEqualTo("msg-123");
        assertThat(capturedAuth.get()).isEqualTo("Bearer test-sms-bearer-token");
        assertThat(capturedIdem.get()).isEqualTo(key.toString());
        assertThat(capturedBody.get()).contains("SAFRTE", "1101999999999999999", "1107999999999999999", "654321");
    }

    @Test
    void handlesAuthFailureMalformedResponseAndReadTimeoutSafely() {
        server.createContext("/send", ex -> {
            String mode = ex.getRequestHeaders().getFirst("Idempotency-Key");
            byte[] resp = "{\"code\":\"UNAUTHORIZED\"}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(401, resp.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(resp); }
        });
        var authFail = adapter(2000L).sendOtp("+919876543210", "111111", UUID.randomUUID());
        assertThat(authFail.outcomeType()).isEqualTo(SmsGatewayAdapter.OutcomeType.PERMANENT_REJECTION);

        server.removeContext("/send");
        server.createContext("/send", ex -> {
            byte[] resp = "not-json".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, resp.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(resp); }
        });
        var malformed = adapter(2000L).sendOtp("+919876543210", "111111", UUID.randomUUID());
        assertThat(malformed.outcomeType()).isEqualTo(SmsGatewayAdapter.OutcomeType.AMBIGUOUS);

        server.removeContext("/send");
        server.createContext("/send", ex -> {
            try { Thread.sleep(1500L); } catch (InterruptedException ignored) {}
            ex.sendResponseHeaders(200, 0);
            ex.close();
        });
        var timeout = adapter(500L).sendOtp("+919876543210", "111111", UUID.randomUUID());
        assertThat(timeout.outcomeType()).isEqualTo(SmsGatewayAdapter.OutcomeType.AMBIGUOUS);
        assertThat(timeout.transportStage()).isEqualTo(SmsGatewayAdapter.TransportStage.IN_FLIGHT_OR_POST_TRANSMIT);
    }

    @Test
    void reconcilesDeliveryStatusViaQueryStatusEndpoint() {
        UUID key = UUID.randomUUID();
        server.createContext("/status/" + key, ex -> {
            byte[] resp = "{\"status\":\"DELIVERED\",\"messageId\":\"msg-999\"}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, resp.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(resp); }
        });
        var status = adapter(2000L).queryStatus(key);
        assertThat(status.outcomeType()).isEqualTo(SmsGatewayAdapter.OutcomeType.DEFINITE_ACCEPTANCE);
        assertThat(status.providerMessageId()).isEqualTo("msg-999");
    }
}
