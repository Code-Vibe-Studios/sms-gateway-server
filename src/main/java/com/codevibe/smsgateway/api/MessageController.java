package com.codevibe.smsgateway.api;

import com.codevibe.smsgateway.domain.Client;
import com.codevibe.smsgateway.domain.SmsMessage;
import com.codevibe.smsgateway.service.MessageService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Called by TMT (or any client) with its API key. */
@RestController
@RequestMapping("/v1/messages")
@RequiredArgsConstructor
public class MessageController {

    private final MessageService service;

    @PostMapping
    public ResponseEntity<Dto.SendResponse> send(@Valid @RequestBody Dto.SendRequest body, HttpServletRequest req) {
        SmsMessage m = service.create(client(req), body);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(new Dto.SendResponse(m.getId(), m.getStatus(), m.getExpiresAt()));
    }

    @GetMapping("/{id}")
    public Dto.MessageView get(@PathVariable String id, HttpServletRequest req) {
        return Dto.MessageView.of(service.getForClient(client(req), id));
    }

    private static Client client(HttpServletRequest req) {
        return (Client) req.getAttribute(GatewayAuthFilter.CLIENT_ATTR);
    }
}
