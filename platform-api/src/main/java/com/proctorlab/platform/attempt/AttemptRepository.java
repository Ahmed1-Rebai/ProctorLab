package com.proctorlab.platform.attempt;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface AttemptRepository extends JpaRepository<Attempt, UUID> {

	Optional<Attempt> findBySessionIdAndCandidateId(UUID sessionId, String candidateId);

	List<Attempt> findByCandidateIdAndSessionIdIn(String candidateId, Collection<UUID> sessionIds);

	List<Attempt> findBySessionId(UUID sessionId);

}
