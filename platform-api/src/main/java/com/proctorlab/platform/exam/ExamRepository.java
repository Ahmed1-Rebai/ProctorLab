package com.proctorlab.platform.exam;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface ExamRepository extends JpaRepository<Exam, UUID> {

	/** One row per exam of the current institution, newest changes first. */
	@Query("""
			select new com.proctorlab.platform.exam.ExamApi$ExamSummary(
			    e.id, e.title, e.durationMinutes, e.securityLevel, count(i), coalesce(sum(i.points), 0), e.updatedAt)
			from Exam e left join e.items i
			group by e.id, e.title, e.durationMinutes, e.securityLevel, e.updatedAt
			order by e.updatedAt desc
			""")
	List<ExamApi.ExamSummary> summaries();

}
