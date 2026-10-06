package com.proctorlab.platform.account;

import java.util.List;

/** Where accounts, organizations (groups) and roles live: Keycloak (see {@link KeycloakAdminDirectory}). */
interface IdentityDirectory {

	/** The id of the group with this name, created if it does not exist. */
	String ensureGroup(String name);

	/** Whether a group with this name exists. */
	boolean groupExists(String name);

	void addToGroup(String userId, String groupId);

	/** Gives the user these realm roles (teacher, admin, student...). */
	void grantRealmRoles(String userId, List<String> roles);

}
