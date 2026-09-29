package com.proctorlab.platform.tenancy;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface InstitutionRepository extends JpaRepository<Institution, String> {

	/** Creates the institution the first time one of its users signs in; does nothing afterwards. */
	@Modifying
	@Query(value = "insert into institutions (id, name) values (:id, :name) on conflict (id) do nothing", nativeQuery = true)
	void createIfAbsent(String id, String name);

}
