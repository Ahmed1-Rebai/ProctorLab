package com.proctorlab.platform.identity;

import java.util.Collection;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Looks up people of the current institution, e.g. to show names next to results. */
@Service
@Transactional(readOnly = true)
public class UserDirectory {

	private final UserAccountRepository users;

	UserDirectory(UserAccountRepository users) {
		this.users = users;
	}

	public Map<String, UserAccount> byId(Collection<String> ids) {
		return users.findAllById(ids).stream().collect(Collectors.toMap(UserAccount::getId, Function.identity()));
	}

}
