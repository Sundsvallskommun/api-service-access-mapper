package se.sundsvall.accessmapper.configuration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import se.sundsvall.accessmapper.Application;

import static org.assertj.core.api.Assertions.assertThat;
import static se.sundsvall.accessmapper.configuration.AuthorizationProperties.Mode.OFF;

@SpringBootTest(classes = Application.class)
@ActiveProfiles("junit")
class AuthorizationPropertiesTest {

	@Autowired
	private AuthorizationProperties properties;

	@Test
	void testProperties() {
		assertThat(properties.mode()).isEqualTo(OFF);
		assertThat(properties.namespace()).isEqualTo("access-mapper");
		assertThat(properties.wso2().headerName()).isNull();
		assertThat(properties.wso2().userClaim()).isEqualTo("sub");
		assertThat(properties.wso2().trustedUsers()).isEmpty();
	}
}
