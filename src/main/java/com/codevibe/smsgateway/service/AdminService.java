package com.codevibe.smsgateway.service;

import com.codevibe.smsgateway.api.ApiException;
import com.codevibe.smsgateway.api.Dto;
import com.codevibe.smsgateway.config.GatewayProperties;
import com.codevibe.smsgateway.domain.ApiKey;
import com.codevibe.smsgateway.domain.Client;
import com.codevibe.smsgateway.domain.Device;
import com.codevibe.smsgateway.domain.MessageStatus;
import com.codevibe.smsgateway.domain.MessageTemplate;
import com.codevibe.smsgateway.repo.ApiKeyRepository;
import com.codevibe.smsgateway.repo.ClientRepository;
import com.codevibe.smsgateway.repo.DeviceRepository;
import com.codevibe.smsgateway.repo.MessageRepository;
import com.codevibe.smsgateway.repo.TemplateRepository;
import com.codevibe.smsgateway.util.Hashing;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminService {

    private final ClientRepository clients;
    private final ApiKeyRepository apiKeys;
    private final TemplateRepository templates;
    private final DeviceRepository devices;
    private final MessageRepository messages;
    private final GatewayProperties props;

    @Transactional
    public Dto.ClientView createClient(Dto.CreateClientRequest req) {
        Client c = new Client();
        c.setName(req.name());
        if (req.allowedCountryCodes() != null && !req.allowedCountryCodes().isBlank()) {
            c.setAllowedCountryCodes(req.allowedCountryCodes().trim());
        }
        if (req.rateLimitPerMinute() != null) {
            c.setRateLimitPerMinute(req.rateLimitPerMinute());
        }
        clients.save(c);
        return new Dto.ClientView(c.getId(), c.getName(), c.getStatus(), c.getRateLimitPerMinute(), c.getAllowedCountryCodes(), c.getWebhookUrl());
    }

    @Transactional(readOnly = true)
    public List<Dto.ClientView> listClients() {
        return clients.findAll().stream()
                .map(c -> new Dto.ClientView(c.getId(), c.getName(), c.getStatus(), c.getRateLimitPerMinute(),
                        c.getAllowedCountryCodes(), c.getWebhookUrl()))
                .toList();
    }

    /** Sets or removes the webhook. A new secret is generated each time a URL is set and returned once. */
    @Transactional
    public Dto.WebhookView setWebhook(Long clientId, Dto.SetWebhookRequest req) {
        Client c = clients.findById(clientId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CLIENT_NOT_FOUND", "No such client"));
        String url = req.url() == null ? "" : req.url().trim();
        if (url.isEmpty()) {
            c.setWebhookUrl(null);
            c.setWebhookSecret(null);
            return new Dto.WebhookView(null, null);
        }
        validateWebhookUrl(url);
        String secret = Hashing.randomToken("whsec_", 32);
        c.setWebhookUrl(url);
        c.setWebhookSecret(secret);
        return new Dto.WebhookView(url, secret);
    }

    private static void validateWebhookUrl(String url) {
        java.net.URI uri;
        try {
            uri = java.net.URI.create(url);
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_WEBHOOK_URL", "Not a valid URL");
        }
        String scheme = uri.getScheme();
        if (uri.getHost() == null || scheme == null || !(scheme.equals("https") || scheme.equals("http"))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_WEBHOOK_URL", "Use an http or https URL");
        }
    }

    @Transactional(readOnly = true)
    public List<Dto.ApiKeyView> listKeys(Long clientId) {
        requireClient(clientId);
        return apiKeys.findByClientIdOrderById(clientId).stream()
                .map(k -> new Dto.ApiKeyView(k.getId(), k.getKeyPrefix(), k.getCreatedAt(), k.getLastUsedAt(), k.getRevokedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Dto.TemplateView> listTemplates(Long clientId) {
        requireClient(clientId);
        return templates.findByClientIdOrderByName(clientId).stream()
                .map(t -> new Dto.TemplateView(t.getId(), t.getName(), t.getBody(), t.getTtlSeconds()))
                .toList();
    }

    /** Edits a template. Messages already queued keep the text they were rendered with. */
    @Transactional
    public Dto.TemplateView updateTemplate(Long clientId, Long templateId, Dto.UpdateTemplateRequest req) {
        MessageTemplate t = templates.findById(templateId)
                .filter(x -> x.getClientId().equals(clientId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TEMPLATE_NOT_FOUND", "No such template"));
        if (req.name() != null && !req.name().isBlank() && !req.name().equals(t.getName())) {
            if (templates.findByClientIdAndName(clientId, req.name()).isPresent()) {
                throw new ApiException(HttpStatus.CONFLICT, "TEMPLATE_EXISTS", "A template with this name already exists");
            }
            t.setName(req.name());
        }
        if (req.body() != null && !req.body().isBlank()) {
            t.setBody(req.body());
        }
        if (req.ttlSeconds() != null) {
            t.setTtlSeconds(req.ttlSeconds());
        }
        return new Dto.TemplateView(t.getId(), t.getName(), t.getBody(), t.getTtlSeconds());
    }

    /** Messages still waiting for the phone, oldest first. */
    @Transactional(readOnly = true)
    public Dto.QueueView queue() {
        List<Dto.AdminMessageView> active = messages
                .findByStatusInOrderByCreatedAtAsc(List.of(MessageStatus.QUEUED, MessageStatus.DISPATCHED)).stream()
                .map(m -> new Dto.AdminMessageView(m.getId(), m.getClientId(), mask(m.getDestination()),
                        m.getStatus(), m.getAttempts(), m.getFailureReason(), m.getCreatedAt()))
                .toList();
        return new Dto.QueueView(active.size(), active);
    }

    /** The raw key is returned once; only its hash is stored. */
    @Transactional
    public Dto.KeyView createKey(Long clientId) {
        requireClient(clientId);
        String raw = Hashing.randomToken("sgk_", 32);
        ApiKey key = new ApiKey();
        key.setClientId(clientId);
        key.setKeyPrefix(raw.substring(0, 8));
        key.setKeyHash(Hashing.sha256Hex(raw));
        apiKeys.save(key);
        return new Dto.KeyView(key.getId(), key.getKeyPrefix(), raw);
    }

    @Transactional
    public void revokeKey(Long keyId) {
        ApiKey key = apiKeys.findById(keyId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "KEY_NOT_FOUND", "No such key"));
        if (key.getRevokedAt() == null) {
            key.setRevokedAt(Instant.now());
        }
    }

    @Transactional
    public Dto.TemplateView createTemplate(Long clientId, Dto.CreateTemplateRequest req) {
        requireClient(clientId);
        if (templates.findByClientIdAndName(clientId, req.name()).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "TEMPLATE_EXISTS", "A template with this name already exists");
        }
        MessageTemplate t = new MessageTemplate();
        t.setClientId(clientId);
        t.setName(req.name());
        t.setBody(req.body());
        t.setTtlSeconds(req.ttlSeconds() != null ? req.ttlSeconds() : props.defaultTtlSeconds());
        templates.save(t);
        return new Dto.TemplateView(t.getId(), t.getName(), t.getBody(), t.getTtlSeconds());
    }

    /** The device secret is returned once; the phone is configured with it. */
    @Transactional
    public Dto.DeviceCreated createDevice(Dto.CreateDeviceRequest req) {
        String secret = Hashing.randomToken("sgd_", 32);
        Device d = new Device();
        d.setName(req.name());
        d.setSecretHash(Hashing.sha256Hex(secret));
        devices.save(d);
        return new Dto.DeviceCreated(d.getId(), d.getName(), secret);
    }

    @Transactional(readOnly = true)
    public List<Dto.DeviceView> listDevices() {
        Instant cutoff = Instant.now().minusSeconds(props.deviceOfflineSeconds());
        return devices.findAll().stream()
                .map(d -> new Dto.DeviceView(d.getId(), d.getName(),
                        d.getLastHeartbeat() != null && d.getLastHeartbeat().isAfter(cutoff),
                        d.getLastHeartbeat(), d.getBatteryPercent(), d.getCharging(), d.getSimState()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Dto.AdminMessageView> recentMessages(int limit) {
        int size = Math.max(1, Math.min(limit, 200));
        return messages.findAllByOrderByCreatedAtDesc(PageRequest.of(0, size)).stream()
                .map(m -> new Dto.AdminMessageView(m.getId(), m.getClientId(), mask(m.getDestination()),
                        m.getStatus(), m.getAttempts(), m.getFailureReason(), m.getCreatedAt()))
                .toList();
    }

    private void requireClient(Long id) {
        if (!clients.existsById(id)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "CLIENT_NOT_FOUND", "No such client");
        }
    }

    private static String mask(String number) {
        if (number == null || number.length() <= 4) {
            return "****";
        }
        return "******" + number.substring(number.length() - 4);
    }
}
