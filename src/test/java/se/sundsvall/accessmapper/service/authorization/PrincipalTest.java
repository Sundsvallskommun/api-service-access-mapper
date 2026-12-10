package se.sundsvall.accessmapper.service.authorization;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static se.sundsvall.accessmapper.service.authorization.Principal.Type.AD_ACCOUNT;
import static se.sundsvall.accessmapper.service.authorization.Principal.Type.WSO2;

class PrincipalTest {

	@Test
	void adAccount() {
		final var principal = Principal.adAccount("joe01doe");

		assertThat(principal.type()).isEqualTo(AD_ACCOUNT);
		assertThat(principal.id()).isEqualTo("joe01doe");
		assertThat(principal.isAdAccount()).isTrue();
		assertThat(principal.userId()).isEqualTo("joe01doe");
	}

	@Test
	void wso2() {
		final var principal = Principal.wso2("access-loader");

		assertThat(principal.type()).isEqualTo(WSO2);
		assertThat(principal.id()).isEqualTo("access-loader");
		assertThat(principal.isAdAccount()).isFalse();
		assertThat(principal.userId()).isEqualTo("wso2:access-loader");
	}
}
