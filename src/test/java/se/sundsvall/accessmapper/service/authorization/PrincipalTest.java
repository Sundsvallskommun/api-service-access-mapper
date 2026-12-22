package se.sundsvall.accessmapper.service.authorization;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static se.sundsvall.accessmapper.service.authorization.Principal.Type.AD_ACCOUNT;
import static se.sundsvall.accessmapper.service.authorization.Principal.Type.CLIENT;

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
	void client() {
		final var principal = Principal.client("access-loader");

		assertThat(principal.type()).isEqualTo(CLIENT);
		assertThat(principal.id()).isEqualTo("access-loader");
		assertThat(principal.isAdAccount()).isFalse();
		assertThat(principal.userId()).isEqualTo("client:access-loader");
	}
}
