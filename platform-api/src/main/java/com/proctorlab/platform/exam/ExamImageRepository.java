package com.proctorlab.platform.exam;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface ExamImageRepository extends JpaRepository<ExamImage, UUID> {

	List<ExamImage> findByExamId(UUID examId);

}
