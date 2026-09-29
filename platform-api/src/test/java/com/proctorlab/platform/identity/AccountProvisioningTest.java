package com.proctorlab.platform.identity;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AccountProvisioningTest {

	@Test
	void turnsTheGroupSlugIntoAReadableName() {
		assertThat(AccountProvisioning.displayName("demo-university")).isEqualTo("Demo University");
		assertThat(AccountProvisioning.displayName("esprit_school")).isEqualTo("Esprit School");
	}

}
