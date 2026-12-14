package dev.muazsufi.renewal.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RenewalRepository extends JpaRepository<Renewal, UUID> {

	/** Row-locked read used by every state change so concurrent replies serialise. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from Renewal r where r.id = :id")
	Optional<Renewal> findForUpdate(@Param("id") UUID id);

	@Query("select r from Renewal r where r.status = dev.muazsufi.renewal.domain.RenewalStatus.PENDING and r.deadlineAt < :now order by r.deadlineAt")
	List<Renewal> findPendingPastDeadline(@Param("now") Instant now);

}
