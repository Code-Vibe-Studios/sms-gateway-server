package com.codevibe.smsgateway.repo;

import com.codevibe.smsgateway.domain.MessageStatus;
import com.codevibe.smsgateway.domain.SmsMessage;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MessageRepository extends JpaRepository<SmsMessage, String> {

    Optional<SmsMessage> findByClientIdAndIdempotencyKeyAndCreatedAtAfter(Long clientId, String idempotencyKey, Instant after);

    long countByClientIdAndCreatedAtAfter(Long clientId, Instant after);

    long countByDestinationAndCreatedAtAfter(String destination, Instant after);

    long countByStatusIn(Collection<MessageStatus> statuses);

    List<SmsMessage> findByStatusInAndExpiresAtBefore(Collection<MessageStatus> statuses, Instant before);

    List<SmsMessage> findByStatusAndDispatchedAtBefore(MessageStatus status, Instant before);

    List<SmsMessage> findByStatusInAndBodyIsNotNullAndCreatedAtBefore(Collection<MessageStatus> statuses, Instant before);

    List<SmsMessage> findAllByOrderByCreatedAtDesc(Pageable pageable);

    List<SmsMessage> findByStatusInOrderByCreatedAtAsc(Collection<MessageStatus> statuses);

    List<SmsMessage> findByStatusInAndWebhookDoneFalse(Collection<MessageStatus> statuses);

    @Query("select m from SmsMessage m where m.status = :status and (m.lastPushAt is null or m.lastPushAt < :cutoff)")
    List<SmsMessage> findDueForPush(@Param("status") MessageStatus status, @Param("cutoff") Instant cutoff);

    @Query("select m.id from SmsMessage m where m.status = :status and m.expiresAt > :now "
            + "and (m.deviceId is null or m.deviceId = :deviceId)")
    List<String> findPendingIds(@Param("status") MessageStatus status, @Param("now") Instant now, @Param("deviceId") Long deviceId);
}
