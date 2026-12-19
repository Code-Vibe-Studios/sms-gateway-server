package com.codevibe.smsgateway.repo;

import com.codevibe.smsgateway.domain.Client;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClientRepository extends JpaRepository<Client, Long> {
}
