package se.sundsvall.accessmapper.service.authorization;

import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import se.sundsvall.accessmapper.configuration.AuthorizationProperties;
import se.sundsvall.accessmapper.configuration.AuthorizationProperties.Wso2;
import se.sundsvall.dept44.jwtverification.JwtVerificationProperties;
import se.sundsvall.dept44.jwtverification.JwtVerificationProperties.Verifier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.oauth2.jose.jws.SignatureAlgorithm.RS256;

@ExtendWith(MockitoExtension.class)
class CallerResolverTest {

	private static final String SENT_BY = "X-Sent-By";
	private static final String JWT_HEADER = "x-jwt-assertion";
	private static final String USER_CLAIM = "sub";
	private static final String WSO2_USER = "svc-access-loader";
	private static final String TRUSTED_CLIENT = "svc-draken-avvikelse";

	@Mock
	private ObjectProvider<JwtVerificationProperties> jwtVerificationPropertiesMock;

	private MockHttpServletRequest request;

	@BeforeEach
	void setUp() {
		request = new MockHttpServletRequest();
		RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
	}

	@AfterEach
	void tearDown() {
		RequestContextHolder.resetRequestAttributes();
	}

	@Test
	void noRequest() {
		RequestContextHolder.resetRequestAttributes();

		assertThat(resolver(JWT_HEADER, List.of(TRUSTED_CLIENT)).resolve()).isEmpty();
		verifyNoInteractions(jwtVerificationPropertiesMock);
	}

	@Test
	void adAccountFromTrustedClient() {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of()));
		request.addHeader(SENT_BY, "joe01doe; type=adAccount");
		request.addHeader(JWT_HEADER, jwt(Map.of(USER_CLAIM, TRUSTED_CLIENT.toUpperCase())));

		assertThat(resolver(JWT_HEADER, List.of(TRUSTED_CLIENT)).resolve()).contains(Principal.adAccount("joe01doe"));
	}

	@Test
	void sentByFromUntrustedClientIsIgnored() {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of()));
		request.addHeader(SENT_BY, "super01; type=adAccount");
		request.addHeader(JWT_HEADER, jwt(Map.of(USER_CLAIM, WSO2_USER)));

		// Judged as itself, never as the user it names
		assertThat(resolver(JWT_HEADER, List.of(TRUSTED_CLIENT)).resolve()).contains(Principal.wso2(WSO2_USER));
	}

	@Test
	void sentByFromUnidentifiedCallerIsIgnored() {
		request.addHeader(SENT_BY, "super01; type=adAccount");

		assertThat(resolver(null, List.of(TRUSTED_CLIENT)).resolve()).isEmpty();
		verifyNoInteractions(jwtVerificationPropertiesMock);
	}

	@Test
	void sentByWithoutTrustedUsersIsIgnored() {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of()));
		request.addHeader(SENT_BY, "joe01doe; type=adAccount");
		request.addHeader(JWT_HEADER, jwt(Map.of(USER_CLAIM, TRUSTED_CLIENT)));

		assertThat(resolver(JWT_HEADER, List.of()).resolve()).contains(Principal.wso2(TRUSTED_CLIENT));
	}

	@Test
	void anyCallerTrustedWithWildcard() {
		request.addHeader(SENT_BY, "joe01doe; type=adAccount");

		assertThat(resolver(null, List.of("*")).resolve()).contains(Principal.adAccount("joe01doe"));
		verifyNoInteractions(jwtVerificationPropertiesMock);
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"wso2:access-loader; type=adAccount",
		"joe/01doe; type=adAccount",
		"e9f1319d-0aae-4fc4-bc31-91eb39e02fb5; type=partyId",
		"joe01doe; type=custom",
		"joe01doe"
	})
	void sentByThatIsNotAnAdAccountGivesNoCaller(final String sentBy) {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of()));
		request.addHeader(SENT_BY, sentBy);
		request.addHeader(JWT_HEADER, jwt(Map.of(USER_CLAIM, TRUSTED_CLIENT)));

		// Never falls back on the WSO2 user: a call on behalf of someone is not judged by the client's rights
		assertThat(resolver(JWT_HEADER, List.of(TRUSTED_CLIENT)).resolve()).isEmpty();
	}

	@Test
	void wso2UserFromVerifiedJwt() {
		givenVerification(true, List.of(), verifier(JWT_HEADER.toUpperCase(), List.of()));
		request.addHeader(JWT_HEADER, jwt(Map.of(USER_CLAIM, WSO2_USER)));

		assertThat(resolver(JWT_HEADER, List.of()).resolve()).contains(Principal.wso2(WSO2_USER));
	}

	@Test
	void wso2UserFromConfiguredClaim() {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of()));
		request.addHeader(JWT_HEADER, jwt(Map.of(USER_CLAIM, "someone-else", "http://wso2.org/claims/enduser", WSO2_USER)));

		final var resolver = new CallerResolver(new AuthorizationProperties(null, "ACCESS_MAPPER", new Wso2(JWT_HEADER, "http://wso2.org/claims/enduser", List.of())),
			jwtVerificationPropertiesMock);

		assertThat(resolver.resolve()).contains(Principal.wso2(WSO2_USER));
	}

	@Test
	void noHeaderNameConfigured() {
		request.addHeader(JWT_HEADER, jwt(Map.of(USER_CLAIM, WSO2_USER)));

		assertThat(resolver(null, List.of()).resolve()).isEmpty();
		verifyNoInteractions(jwtVerificationPropertiesMock);
	}

	@Test
	void jwtVerificationNotConfigured() {
		lenient().when(jwtVerificationPropertiesMock.getIfAvailable()).thenReturn(null);
		request.addHeader(JWT_HEADER, jwt(Map.of(USER_CLAIM, WSO2_USER)));

		assertThat(resolver(JWT_HEADER, List.of()).resolve()).isEmpty();
	}

	@Test
	void jwtVerificationDisabled() {
		givenVerification(false, List.of(), verifier(JWT_HEADER, List.of()));
		request.addHeader(JWT_HEADER, jwt(Map.of(USER_CLAIM, WSO2_USER)));

		assertThat(resolver(JWT_HEADER, List.of()).resolve()).isEmpty();
	}

	@Test
	void headerNotVerified() {
		givenVerification(true, List.of(), verifier("x-other-jwt", List.of()));
		request.addHeader(JWT_HEADER, jwt(Map.of(USER_CLAIM, WSO2_USER)));

		assertThat(resolver(JWT_HEADER, List.of()).resolve()).isEmpty();
	}

	@Test
	void pathsExcludedFromVerification() {
		givenVerification(true, List.of("/public"), verifier(JWT_HEADER, List.of()));
		request.addHeader(JWT_HEADER, jwt(Map.of(USER_CLAIM, WSO2_USER)));

		assertThat(resolver(JWT_HEADER, List.of()).resolve()).isEmpty();
	}

	@Test
	void pathsExcludedFromVerifier() {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of("/public")));
		request.addHeader(JWT_HEADER, jwt(Map.of(USER_CLAIM, WSO2_USER)));

		assertThat(resolver(JWT_HEADER, List.of()).resolve()).isEmpty();
	}

	@Test
	void noJwt() {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of()));

		assertThat(resolver(JWT_HEADER, List.of()).resolve()).isEmpty();
	}

	@Test
	void unparsableJwt() {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of()));
		request.addHeader(JWT_HEADER, "not-a-jwt");

		assertThat(resolver(JWT_HEADER, List.of()).resolve()).isEmpty();
	}

	@Test
	void jwtWithoutUserClaim() {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of()));
		request.addHeader(JWT_HEADER, jwt(Map.of("iss", "gateway")));

		assertThat(resolver(JWT_HEADER, List.of()).resolve()).isEmpty();
	}

	private CallerResolver resolver(final String headerName, final List<String> trustedUsers) {
		return new CallerResolver(new AuthorizationProperties(null, "ACCESS_MAPPER", new Wso2(headerName, USER_CLAIM, trustedUsers)), jwtVerificationPropertiesMock);
	}

	private void givenVerification(final boolean enabled, final List<String> excludedPaths, final Verifier verifier) {
		lenient().when(jwtVerificationPropertiesMock.getIfAvailable()).thenReturn(new JwtVerificationProperties(enabled, excludedPaths, Map.of("gateway", verifier)));
	}

	private static Verifier verifier(final String headerName, final List<String> excludedPaths) {
		return new Verifier(headerName, List.of("https://gateway/jwks"), null, List.of(), excludedPaths, List.of(RS256), Duration.ofSeconds(5), Duration.ofSeconds(10));
	}

	private static String jwt(final Map<String, String> claims) {
		final var builder = new JWTClaimsSet.Builder();
		claims.forEach(builder::claim);
		return new PlainJWT(builder.build()).serialize();
	}
}
