package com.proctorlab.platform.exam;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface ExamSessionRepository extends JpaRepository<ExamSession, UUID> {

	List<ExamSession> findByExamIdOrderByStartsAtDesc(UUID examId);

	boolean existsByExamId(UUID examId);

	@Query("select s from ExamSession s join s.candidates c where c.email = :email order by s.startsAt")
	List<ExamSession> findByCandidate(String email);

	/** Checks every institution: access codes are unique across ProctorLab. */
	@Query(value = "select exists (select 1 from exam_sessions where access_code = :code)", nativeQuery = true)
	boolean accessCodeTaken(String code);

}
