package dev.muazsufi.renewal.domain;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RenewalCheckRepository extends JpaRepository<RenewalCheck, RenewalCheckId> {

	List<RenewalCheck> findByIdRenewalId(UUID renewalId);

}
