package com.codevibe.smsgateway.api;

import com.codevibe.smsgateway.config.GatewayProperties;
import com.codevibe.smsgateway.domain.ApiKey;
import com.codevibe.smsgateway.domain.Client;
import com.codevibe.smsgateway.domain.Device;
import com.codevibe.smsgateway.repo.ApiKeyRepository;
import com.codevibe.smsgateway.repo.ClientRepository;
import com.codevibe.smsgateway.repo.DeviceRepository;
import com.codevibe.smsgateway.util.Hashing;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Three credentials, three path prefixes:
 * /v1/messages  -> client API key, /v1/device/ -> device id + secret, /v1/admin/ -> admin token.
 * Everything else (such as /health) is public.
 */
@Component
@RequiredArgsConstructor
public class GatewayAuthFilter extends OncePerRequestFilter {

    public static final String CLIENT_ATTR = "gateway.client";
    public static final String DEVICE_ID_ATTR = "gateway.deviceId";

    private final ApiKeyRepository apiKeys;
    private final ClientRepository clients;
    private final DeviceRepository devices;
    private final GatewayProperties props;
    private final ObjectMapper mapper;

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String path = req.getRequestURI();
        try {
            if (path.startsWith("/v1/messages")) {
                authenticateClient(req);
            } else if (path.startsWith("/v1/device/")) {
                authenticateDevice(req);
            } else if (path.startsWith("/v1/admin/")) {
                authenticateAdmin(req);
            }
        } catch (ApiException e) {
            res.setStatus(e.getStatus().value());
            res.setContentType(MediaType.APPLICATION_JSON_VALUE);
            mapper.writeValue(res.getOutputStream(), ErrorBody.of(e.getCode(), e.getMessage()));
            return;
        }
        chain.doFilter(req, res);
    }

    private void authenticateClient(HttpServletRequest req) {
        ApiException invalid = new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_API_KEY",
                "Missing, wrong or revoked API key");
        ApiKey key = apiKeys.findByKeyHash(Hashing.sha256Hex(bearer(req)))
                .filter(k -> k.getRevokedAt() == null)
                .orElseThrow(() -> invalid);
        Client client = clients.findById(key.getClientId())
                .filter(c -> "ACTIVE".equals(c.getStatus()))
                .orElseThrow(() -> invalid);
        key.setLastUsedAt(Instant.now());
        apiKeys.save(key);
        req.setAttribute(CLIENT_ATTR, client);
    }

    private void authenticateDevice(HttpServletRequest req) {
        ApiException invalid = new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_DEVICE_CREDENTIALS",
                "Missing or wrong device id or secret");
        long deviceId;
        try {
            deviceId = Long.parseLong(String.valueOf(req.getHeader("X-Device-Id")).trim());
        } catch (NumberFormatException e) {
            throw invalid;
        }
        Device device = devices.findById(deviceId)
                .filter(d -> "ACTIVE".equals(d.getStatus()))
                .orElseThrow(() -> invalid);
        if (!Hashing.constantTimeEquals(device.getSecretHash(), Hashing.sha256Hex(bearer(req)))) {
            throw invalid;
        }
        req.setAttribute(DEVICE_ID_ATTR, device.getId());
    }

    private void authenticateAdmin(HttpServletRequest req) {
        String expected = props.adminToken();
        if (expected == null || expected.isBlank() || !Hashing.constantTimeEquals(expected, bearer(req))) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_ADMIN_TOKEN", "Missing or wrong admin token");
        }
    }

    private static String bearer(HttpServletRequest req) {
        String header = req.getHeader("Authorization");
        if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return header.substring(7).trim();
        }
        return "";
    }
}
