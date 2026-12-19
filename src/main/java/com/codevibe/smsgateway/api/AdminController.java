package com.codevibe.smsgateway.api;

import com.codevibe.smsgateway.service.AdminService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Owner-only management API, guarded by the admin token. */
@RestController
@RequestMapping("/v1/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService admin;

    @PostMapping("/clients")
    public ResponseEntity<Dto.ClientView> createClient(@Valid @RequestBody Dto.CreateClientRequest body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(admin.createClient(body));
    }

    @GetMapping("/clients")
    public List<Dto.ClientView> clients() {
        return admin.listClients();
    }

    @PutMapping("/clients/{clientId}/webhook")
    public Dto.WebhookView setWebhook(@PathVariable Long clientId, @Valid @RequestBody Dto.SetWebhookRequest body) {
        return admin.setWebhook(clientId, body);
    }

    @GetMapping("/clients/{clientId}/keys")
    public List<Dto.ApiKeyView> keys(@PathVariable Long clientId) {
        return admin.listKeys(clientId);
    }

    @GetMapping("/clients/{clientId}/templates")
    public List<Dto.TemplateView> templates(@PathVariable Long clientId) {
        return admin.listTemplates(clientId);
    }

    @PutMapping("/clients/{clientId}/templates/{templateId}")
    public Dto.TemplateView updateTemplate(@PathVariable Long clientId, @PathVariable Long templateId,
                                           @Valid @RequestBody Dto.UpdateTemplateRequest body) {
        return admin.updateTemplate(clientId, templateId, body);
    }

    @GetMapping("/queue")
    public Dto.QueueView queue() {
        return admin.queue();
    }

    @PostMapping("/clients/{clientId}/keys")
    public ResponseEntity<Dto.KeyView> createKey(@PathVariable Long clientId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(admin.createKey(clientId));
    }

    @DeleteMapping("/keys/{keyId}")
    public ResponseEntity<Void> revokeKey(@PathVariable Long keyId) {
        admin.revokeKey(keyId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/clients/{clientId}/templates")
    public ResponseEntity<Dto.TemplateView> createTemplate(@PathVariable Long clientId,
                                                           @Valid @RequestBody Dto.CreateTemplateRequest body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(admin.createTemplate(clientId, body));
    }

    @PostMapping("/devices")
    public ResponseEntity<Dto.DeviceCreated> createDevice(@Valid @RequestBody Dto.CreateDeviceRequest body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(admin.createDevice(body));
    }

    @GetMapping("/devices")
    public List<Dto.DeviceView> devices() {
        return admin.listDevices();
    }

    @GetMapping("/messages")
    public List<Dto.AdminMessageView> messages(@RequestParam(defaultValue = "50") int limit) {
        return admin.recentMessages(limit);
    }
}
