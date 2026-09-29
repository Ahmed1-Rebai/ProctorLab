package com.proctorlab.platform.identity;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserAccountRepository extends JpaRepository<UserAccount, String> {

	/** Records a user on first sign-in, and refreshes their name and email on later ones. */
	@Modifying
	@Query(value = """
			insert into users (id, institution_id, username, display_name, email)
			values (:id, :institutionId, :username, :displayName, :email)
			on conflict (id) do update
			set username = excluded.username, display_name = excluded.display_name, email = excluded.email
			""", nativeQuery = true)
	void upsert(String id, String institutionId, String username, String displayName, String email);

}
