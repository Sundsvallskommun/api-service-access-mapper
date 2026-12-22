package se.sundsvall.accessmapper.service.authorization;

import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import se.sundsvall.accessmapper.configuration.AuthorizationProperties.Client;
import se.sundsvall.dept44.jwtverification.JwtVerificationProperties;
import se.sundsvall.dept44.jwtverification.JwtVerificationProperties.Verifier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.oauth2.jose.jws.SignatureAlgorithm.RS256;

@ExtendWith(MockitoExtension.class)
class CallerResolverTest {

	private static final String SENT_BY = "X-Sent-By";
	private static final String JWT_HEADER = "x-client-jwt";
	private static final String ID_CLAIM = "sub";
	private static final String CLIENT_ID = "DOMAIN/access-loader";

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

		assertThat(resolver(JWT_HEADER).resolve()).isEqualTo(Caller.UNIDENTIFIED);
		verifyNoInteractions(jwtVerificationPropertiesMock);
	}

	@Test
	void clientNamingUser() {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of()));
		request.addHeader(SENT_BY, "joe01doe; type=adAccount");
		request.addHeader(JWT_HEADER, jwt(Map.of(ID_CLAIM, CLIENT_ID)));

		assertThat(resolver(JWT_HEADER).resolve())
			.isEqualTo(new Caller(Optional.of(Principal.client(CLIENT_ID)), true, Optional.of(Principal.adAccount("joe01doe"))));
	}

	@Test
	void clientNamingNoUser() {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of()));
		request.addHeader(JWT_HEADER, jwt(Map.of(ID_CLAIM, CLIENT_ID)));

		assertThat(resolver(JWT_HEADER).resolve())
			.isEqualTo(new Caller(Optional.of(Principal.client(CLIENT_ID)), false, Optional.empty()));
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"client:access-loader; type=adAccount",
		"joe/01doe; type=adAccount",
		"e9f1319d-0aae-4fc4-bc31-91eb39e02fb5; type=partyId",
		"joe01doe; type=custom",
		"joe01doe",
		" ",
		""
	})
	void clientNamingInvalidUser(final String sentBy) {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of()));
		request.addHeader(SENT_BY, sentBy);
		request.addHeader(JWT_HEADER, jwt(Map.of(ID_CLAIM, CLIENT_ID)));

		// Still told apart from a call naming no user, as it must not be judged as the client's own
		assertThat(resolver(JWT_HEADER).resolve())
			.isEqualTo(new Caller(Optional.of(Principal.client(CLIENT_ID)), true, Optional.empty()));
	}

	@Test
	void clientFromVerifiedJwt() {
		givenVerification(true, List.of(), verifier(JWT_HEADER.toUpperCase(), List.of()));
		request.addHeader(JWT_HEADER, jwt(Map.of(ID_CLAIM, CLIENT_ID)));

		assertThat(resolver(JWT_HEADER).resolve().client()).contains(Principal.client(CLIENT_ID));
	}

	@Test
	void clientFromConfiguredClaim() {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of()));
		request.addHeader(JWT_HEADER, jwt(Map.of(ID_CLAIM, "someone-else", "https://example.com/claims/client", CLIENT_ID)));

		final var resolver = new CallerResolver(new AuthorizationProperties(null, "ACCESS_MAPPER", new Client(JWT_HEADER, "https://example.com/claims/client")),
			jwtVerificationPropertiesMock);

		assertThat(resolver.resolve().client()).contains(Principal.client(CLIENT_ID));
	}

	@Test
	void noHeaderNameConfigured() {
		request.addHeader(JWT_HEADER, jwt(Map.of(ID_CLAIM, CLIENT_ID)));

		assertThat(resolver(null).resolve().client()).isEmpty();
		verifyNoInteractions(jwtVerificationPropertiesMock);
	}

	@Test
	void jwtVerificationNotConfigured() {
		lenient().when(jwtVerificationPropertiesMock.getIfAvailable()).thenReturn(null);
		request.addHeader(JWT_HEADER, jwt(Map.of(ID_CLAIM, CLIENT_ID)));

		assertThat(resolver(JWT_HEADER).resolve().client()).isEmpty();
	}

	@Test
	void jwtVerificationDisabled() {
		givenVerification(false, List.of(), verifier(JWT_HEADER, List.of()));
		request.addHeader(JWT_HEADER, jwt(Map.of(ID_CLAIM, CLIENT_ID)));

		assertThat(resolver(JWT_HEADER).resolve().client()).isEmpty();
	}

	@Test
	void headerNotVerified() {
		givenVerification(true, List.of(), verifier("x-other-jwt", List.of()));
		request.addHeader(JWT_HEADER, jwt(Map.of(ID_CLAIM, CLIENT_ID)));

		assertThat(resolver(JWT_HEADER).resolve().client()).isEmpty();
	}

	@Test
	void pathsExcludedFromVerification() {
		givenVerification(true, List.of("/public"), verifier(JWT_HEADER, List.of()));
		request.addHeader(JWT_HEADER, jwt(Map.of(ID_CLAIM, CLIENT_ID)));

		assertThat(resolver(JWT_HEADER).resolve().client()).isEmpty();
	}

	@Test
	void pathsExcludedFromVerifier() {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of("/public")));
		request.addHeader(JWT_HEADER, jwt(Map.of(ID_CLAIM, CLIENT_ID)));

		assertThat(resolver(JWT_HEADER).resolve().client()).isEmpty();
	}

	@Test
	void noJwt() {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of()));

		assertThat(resolver(JWT_HEADER).resolve().client()).isEmpty();
	}

	@Test
	void unparsableJwt() {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of()));
		request.addHeader(JWT_HEADER, "not-a-jwt");

		assertThat(resolver(JWT_HEADER).resolve().client()).isEmpty();
	}

	@Test
	void jwtWithoutIdClaim() {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of()));
		request.addHeader(JWT_HEADER, jwt(Map.of("iss", "gateway")));

		assertThat(resolver(JWT_HEADER).resolve().client()).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"DOMAIN/áccess-loader", "DOMAIN/access-loader ", "DOMAIN/access loader", " ", ""
	})
	void clientIdTheDatabaseCouldTakeForAnother(final String clientId) {
		givenVerification(true, List.of(), verifier(JWT_HEADER, List.of()));
		request.addHeader(JWT_HEADER, jwt(Map.of(ID_CLAIM, clientId)));

		assertThat(resolver(JWT_HEADER).resolve().client()).isEmpty();
	}

	private CallerResolver resolver(final String headerName) {
		return new CallerResolver(new AuthorizationProperties(null, "ACCESS_MAPPER", new Client(headerName, ID_CLAIM)), jwtVerificationPropertiesMock);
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
