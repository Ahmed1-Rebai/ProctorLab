package com.proctorlab.platform.environment;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface EnvironmentRepository extends JpaRepository<Environment, UUID> {

	List<Environment> findAllByOrderByNameAsc();

}
