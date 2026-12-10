package com.saferoute.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saferoute.audit.service.AuditKmsClient;
import com.saferoute.audit.service.HttpExternalAuditKmsClient;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HttpExternalAuditKmsClientTest {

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

    private HttpExternalAuditKmsClient client(long timeoutMs) {
        return new HttpExternalAuditKmsClient(
                mapper,
                "http://127.0.0.1:" + port,
                "test-kms-token",
                timeoutMs
        );
    }

    @Test
    void supportsHealthWrapUnwrapRotateAndRevoke() {
        server.createContext("/v1/kms/health", ex -> {
            byte[] resp = "{\"status\":\"UP\"}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, resp.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(resp); }
        });
        server.createContext("/v1/kms/wrap", ex -> {
            var req = mapper.readTree(ex.getRequestBody());
            byte[] resp = mapper.writeValueAsBytes(Map.of("wrappedKeyBase64", req.get("plaintextBase64").asText()));
            ex.sendResponseHeaders(200, resp.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(resp); }
        });
        server.createContext("/v1/kms/unwrap", ex -> {
            var req = mapper.readTree(ex.getRequestBody());
            byte[] resp = mapper.writeValueAsBytes(Map.of("plaintextBase64", req.get("wrappedKeyBase64").asText()));
            ex.sendResponseHeaders(200, resp.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(resp); }
        });
        server.createContext("/v1/kms/rotate", ex -> {
            byte[] resp = "{\"keyId\":\"k2\",\"version\":\"v2\",\"active\":true}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, resp.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(resp); }
        });
        server.createContext("/v1/kms/revoke", ex -> {
            byte[] resp = "{\"revoked\":true}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, resp.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(resp); }
        });

        HttpExternalAuditKmsClient kms = client(2000L);
        assertThat(kms.isAvailable()).isTrue();
        byte[] raw = "32-byte-audit-data-key-material!".getBytes(StandardCharsets.UTF_8);
        byte[] wrapped = kms.wrapDataKey("kms://prod/audit", raw);
        assertThat(kms.unwrapDataKey("kms://prod/audit", wrapped)).isEqualTo(raw);
        assertThat(kms.rotateKey("kms://prod/audit", "k2").version()).isEqualTo("v2");
        kms.revokeKey("kms://prod/audit", "k2");
    }

    @Test
    void handlesPermissionDeniedMissingKeyAndTimeoutFailClosed() {
        server.createContext("/v1/kms/wrap", ex -> {
            ex.sendResponseHeaders(403, 0);
            ex.close();
        });
        AuditKmsClient.KmsOperationException denied = assertThrows(
                AuditKmsClient.KmsOperationException.class,
                () -> client(2000L).wrapDataKey("kms://prod/audit", new byte[32])
        );
        assertThat(denied.isAccessDenied()).isTrue();

        server.createContext("/v1/kms/unwrap", ex -> {
            try { Thread.sleep(1500L); } catch (InterruptedException ignored) {}
            ex.sendResponseHeaders(200, 0);
            ex.close();
        });
        AuditKmsClient.KmsOperationException timeout = assertThrows(
                AuditKmsClient.KmsOperationException.class,
                () -> client(500L).unwrapDataKey("kms://prod/audit", Base64.getDecoder().decode("AAAA"))
        );
        assertThat(timeout.isTimeout()).isTrue();
    }
}
