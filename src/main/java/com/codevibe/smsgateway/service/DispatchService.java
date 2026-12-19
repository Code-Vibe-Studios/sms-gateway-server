package com.codevibe.smsgateway.service;

import com.codevibe.smsgateway.config.GatewayProperties;
import com.codevibe.smsgateway.domain.Device;
import com.codevibe.smsgateway.domain.MessageEvent;
import com.codevibe.smsgateway.domain.MessageStatus;
import com.codevibe.smsgateway.domain.SmsMessage;
import com.codevibe.smsgateway.push.PushService;
import com.codevibe.smsgateway.repo.DeviceRepository;
import com.codevibe.smsgateway.repo.MessageEventRepository;
import com.codevibe.smsgateway.repo.MessageRepository;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Service
@RequiredArgsConstructor
public class DispatchService {

    private final MessageRepository messages;
    private final MessageEventRepository events;
    private final DeviceRepository devices;
    private final PushService pushService;
    private final GatewayProperties props;

    /** First push, right after the message is committed. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onQueued(MessageQueuedEvent event) {
        messages.findById(event.messageId()).ifPresent(this::push);
    }

    /**
     * Sends a wake-up push for a queued message. The caller owns the transaction.
     * With no online phone the message stays queued and the scheduler tries again until it expires.
     */
    public void push(SmsMessage m) {
        if (m.getStatus() != MessageStatus.QUEUED) {
            return;
        }
        Instant now = Instant.now();
        Optional<Device> device = devices.findFirstByLastHeartbeatAfterOrderByLastHeartbeatDesc(
                now.minusSeconds(props.deviceOfflineSeconds()));
        if (device.isEmpty()) {
            log.warn("No online device for {}; will retry until it expires", m.getId());
            return;
        }
        Device d = device.get();
        m.setDeviceId(d.getId());
        m.setAttempts(m.getAttempts() + 1);
        m.setLastPushAt(now);
        messages.save(m);
        try {
            pushService.sendWakeUp(d.getFcmToken(), m.getId());
            events.save(MessageEvent.of(m.getId(), "PUSHED", "attempt " + m.getAttempts()));
        } catch (Exception e) {
            log.warn("Push failed for {} (attempt {}): {}", m.getId(), m.getAttempts(), e.getMessage());
            events.save(MessageEvent.of(m.getId(), "PUSH_FAILED", "attempt " + m.getAttempts()));
        }
    }
}
