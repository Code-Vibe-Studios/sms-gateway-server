package com.codevibe.smsgateway.repo;

import com.codevibe.smsgateway.domain.Device;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeviceRepository extends JpaRepository<Device, Long> {

    /** Most recently active device that has checked in after the cutoff. */
    Optional<Device> findFirstByLastHeartbeatAfterOrderByLastHeartbeatDesc(Instant cutoff);

    Optional<Device> findFirstByLastHeartbeatIsNotNullOrderByLastHeartbeatDesc();
}
