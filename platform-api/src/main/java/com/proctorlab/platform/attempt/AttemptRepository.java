package com.proctorlab.platform.attempt;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface AttemptRepository extends JpaRepository<Attempt, UUID> {

	/**
	 * Loads the attempt and locks its row until the transaction ends, so that two requests changing
	 * the same attempt (answers saved a few milliseconds apart, a save racing the submit) run one
	 * after the other instead of failing on the optimistic-lock version.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from Attempt a where a.id = :id")
	Optional<Attempt> findByIdForUpdate(UUID id);

	Optional<Attempt> findBySessionIdAndCandidateId(UUID sessionId, String candidateId);

	List<Attempt> findByCandidateIdAndSessionIdIn(String candidateId, Collection<UUID> sessionIds);

	List<Attempt> findBySessionId(UUID sessionId);

}
