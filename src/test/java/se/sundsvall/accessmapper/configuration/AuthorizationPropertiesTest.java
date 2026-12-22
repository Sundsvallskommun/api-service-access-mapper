package se.sundsvall.accessmapper.configuration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import se.sundsvall.accessmapper.Application;
import se.sundsvall.accessmapper.configuration.AuthorizationProperties.Client;
import se.sundsvall.accessmapper.configuration.AuthorizationProperties.Mode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static se.sundsvall.accessmapper.configuration.AuthorizationProperties.Mode.OFF;

@SpringBootTest(classes = Application.class)
@ActiveProfiles("junit")
class AuthorizationPropertiesTest {

	@Autowired
	private AuthorizationProperties properties;

	@Test
	void testProperties() {
		assertThat(properties.mode()).isEqualTo(OFF);
		assertThat(properties.namespace()).isEqualTo("ACCESS_MAPPER");
		assertThat(properties.client().headerName()).isNull();
		assertThat(properties.client().idClaim()).isEqualTo("sub");
	}

	@ParameterizedTest
	@EnumSource(value = Mode.class, names = {
		"LOG", "ENFORCE"
	})
	void headerNameIsRequiredUnlessOff(final Mode mode) {
		final var withoutHeader = new Client(null, "sub");
		final var withBlankHeader = new Client(" ", "sub");

		assertThatIllegalArgumentException().isThrownBy(() -> new AuthorizationProperties(mode, "ACCESS_MAPPER", withoutHeader))
			.withMessageStartingWith("authorization.client.header-name must be set when authorization.mode is " + mode);
		assertThatIllegalArgumentException().isThrownBy(() -> new AuthorizationProperties(mode, "ACCESS_MAPPER", withBlankHeader));
	}
}
