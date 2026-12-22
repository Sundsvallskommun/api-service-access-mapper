package se.sundsvall.accessmapper;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.jdbc.Sql;
import se.sundsvall.dept44.test.AbstractAppTest;
import se.sundsvall.dept44.test.annotation.wiremock.WireMockAppTestSuite;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static com.nimbusds.jose.JWSAlgorithm.RS256;
import static org.springframework.http.HttpHeaders.CONTENT_TYPE;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpStatus.CREATED;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NO_CONTENT;
import static org.springframework.http.HttpStatus.OK;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

/**
 * Access control with {@code authorization.mode=ENFORCE}. See testdata-authorization-it.sql for the rights:
 * <ul>
 * <li>admin01 may change the users and read the groups of NAMESPACE-1</li>
 * <li>super01 is a member of the superuser AD group, which has {@code **} and {@code ACCESS_MAPPER/**}</li>
 * <li>the clients DOMAIN/portal, DOMAIN/limited and DOMAIN/loader have different rights to call on behalf of users</li>
 * </ul>
 */
@WireMockAppTestSuite(files = "classpath:/AccessAuthorizationIT/", classes = Application.class)
@TestPropertySource(properties = {
	"authorization.mode=ENFORCE",
	"authorization.client.header-name=x-client-jwt",
	"authorization.client.id-claim=https://example.com/claims/client",
	"dept44.jwt-verification.enabled=true",
	"dept44.jwt-verification.verifiers.gateway.header-name=x-client-jwt"
})
@Sql({
	"/db/scripts/truncate.sql",
	"/db/scripts/testdata-authorization-it.sql"
})
class AccessAuthorizationIT extends AbstractAppTest {

	private static final String CLIENT_JWT = "x-client-jwt";
	private static final String ID_CLAIM = "https://example.com/claims/client";
	private static final String SENT_BY = "X-Sent-By";
	private static final String NAMESPACE_ADMIN = "admin01; type=adAccount";
	private static final String SUPERUSER = "super01; type=adAccount";
	private static final String USER_PATH = "/2281/%s/access-config/user";
	private static final String GROUP_PATH = "/2281/%s/access-config/group";
	private static final String REQUEST_FILE = "request.json";
	private static final String RESPONSE_FILE = "response.json";
	private static final String KEY_ID = "gateway-key";
	private static final RSAKey GATEWAY_KEY = generateKey();
	private static final RSAKey OTHER_KEY = generateKey();

	/**
	 * Publishes the keys of the gateway. A server of its own, as dept44 caches the keys: stubs in the one of the test suite
	 * must be called in every test that has them.
	 */
	private static final WireMockServer GATEWAY = new WireMockServer(options().dynamicPort());

	static {
		GATEWAY.start();
		GATEWAY.stubFor(get("/jwks").willReturn(okJson(new JWKSet(GATEWAY_KEY.toPublicJWK()).toString())));
	}

	@DynamicPropertySource
	static void gatewayProperties(final DynamicPropertyRegistry registry) {
		registry.add("dept44.jwt-verification.verifiers.gateway.jwk-set-uris[0]", () -> "http://127.0.0.1:" + GATEWAY.port() + "/jwks");
	}

	@AfterAll
	static void stopGateway() {
		GATEWAY.stop();
	}

	@Test
	void test01_getUsersAsNamespaceAdmin() {
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-1"))
			.withHttpMethod(GET)
			.withHeader(CLIENT_JWT, jwt("DOMAIN/portal"))
			.withHeader(SENT_BY, NAMESPACE_ADMIN)
			.withExpectedResponseStatus(OK)
			.withExpectedResponseHeader(CONTENT_TYPE, List.of(APPLICATION_JSON_VALUE))
			.withExpectedResponse(RESPONSE_FILE)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test02_getUsersInOtherNamespace() {
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-2"))
			.withHttpMethod(GET)
			.withHeader(CLIENT_JWT, jwt("DOMAIN/portal"))
			.withHeader(SENT_BY, NAMESPACE_ADMIN)
			.withExpectedResponseStatus(FORBIDDEN)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test03_deleteUserAsNamespaceAdmin() {
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-1") + "/33333333-3333-3333-3333-333333333333")
			.withHttpMethod(DELETE)
			.withHeader(CLIENT_JWT, jwt("DOMAIN/portal"))
			.withHeader(SENT_BY, NAMESPACE_ADMIN)
			.withExpectedResponseStatus(NO_CONTENT)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test04_deleteOwnUser() {
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-1") + "/44444444-4444-4444-4444-444444444444")
			.withHttpMethod(DELETE)
			.withHeader(CLIENT_JWT, jwt("DOMAIN/portal"))
			.withHeader(SENT_BY, NAMESPACE_ADMIN)
			.withExpectedResponseStatus(FORBIDDEN)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test05_createGroupWithReadAccess() {
		setupCall()
			.withServicePath(GROUP_PATH.formatted("NAMESPACE-1"))
			.withHttpMethod(POST)
			.withHeader(CLIENT_JWT, jwt("DOMAIN/portal"))
			.withHeader(SENT_BY, NAMESPACE_ADMIN)
			.withRequest(REQUEST_FILE)
			.withExpectedResponseStatus(FORBIDDEN)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test06_createAdminAsNamespaceAdmin() {
		setupCall()
			.withServicePath(USER_PATH.formatted("ACCESS_MAPPER"))
			.withHttpMethod(POST)
			.withHeader(CLIENT_JWT, jwt("DOMAIN/portal"))
			.withHeader(SENT_BY, NAMESPACE_ADMIN)
			.withRequest(REQUEST_FILE)
			.withExpectedResponseStatus(FORBIDDEN)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test07_createAdminAsSuperuser() {
		setupCall()
			.withServicePath(USER_PATH.formatted("ACCESS_MAPPER"))
			.withHttpMethod(POST)
			.withHeader(CLIENT_JWT, jwt("DOMAIN/portal"))
			.withHeader(SENT_BY, SUPERUSER)
			.withRequest(REQUEST_FILE)
			.withExpectedResponseStatus(CREATED)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test08_getUsersAsClientWithoutRights() {
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-1"))
			.withHttpMethod(GET)
			.withHeader(CLIENT_JWT, jwt("DOMAIN/unknown"))
			.withExpectedResponseStatus(FORBIDDEN)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test09_lookupIsNotAffected() {
		setupCall()
			.withServicePath("/2281/NAMESPACE-1/access/ad/joe01doe")
			.withHttpMethod(GET)
			.withHeader(CLIENT_JWT, jwt("DOMAIN/unknown"))
			.withExpectedResponseStatus(OK)
			.withExpectedResponseHeader(CONTENT_TYPE, List.of(APPLICATION_JSON_VALUE))
			.withExpectedResponse(RESPONSE_FILE)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test10_deleteUserOnBehalfOfUserWithReadDelegate() {
		// Both the client and the user may do this themselves, but the client may not do it on behalf of a user
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-1") + "/33333333-3333-3333-3333-333333333333")
			.withHttpMethod(DELETE)
			.withHeader(CLIENT_JWT, jwt("DOMAIN/limited"))
			.withHeader(SENT_BY, NAMESPACE_ADMIN)
			.withExpectedResponseStatus(FORBIDDEN)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test11_getUsersOnBehalfOfUserWithLimitedDelegate() {
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-1"))
			.withHttpMethod(GET)
			.withHeader(CLIENT_JWT, jwt("DOMAIN/limited"))
			.withHeader(SENT_BY, NAMESPACE_ADMIN)
			.withExpectedResponseStatus(OK)
			.withExpectedResponseHeader(CONTENT_TYPE, List.of(APPLICATION_JSON_VALUE))
			.withExpectedResponse(RESPONSE_FILE)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test12_deleteUserOnBehalfOfInvalidUser() {
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-1") + "/33333333-3333-3333-3333-333333333333")
			.withHttpMethod(DELETE)
			.withHeader(CLIENT_JWT, jwt("DOMAIN/limited"))
			.withHeader(SENT_BY, "not an account")
			.withExpectedResponseStatus(FORBIDDEN)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test13_deleteUserAsClient() {
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-1") + "/33333333-3333-3333-3333-333333333333")
			.withHttpMethod(DELETE)
			.withHeader(CLIENT_JWT, jwt("DOMAIN/loader"))
			.withExpectedResponseStatus(NO_CONTENT)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test14_deleteUserAsClientWithoutDelegateRights() {
		// X-Sent-By is ignored: super01 is not even looked up in AD
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-1") + "/33333333-3333-3333-3333-333333333333")
			.withHttpMethod(DELETE)
			.withHeader(CLIENT_JWT, jwt("DOMAIN/loader"))
			.withHeader(SENT_BY, SUPERUSER)
			.withExpectedResponseStatus(NO_CONTENT)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test15_createClientAndCallAsIt() {
		final var clientJwt = jwt("PERSONAL/access-loader");

		// No rights yet
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-1"))
			.withHttpMethod(GET)
			.withHeader(CLIENT_JWT, clientJwt)
			.withExpectedResponseStatus(FORBIDDEN)
			.sendRequest();

		// A superuser gives the client rights
		setupCall()
			.withServicePath(USER_PATH.formatted("ACCESS_MAPPER"))
			.withHttpMethod(POST)
			.withHeader(CLIENT_JWT, jwt("DOMAIN/portal"))
			.withHeader(SENT_BY, SUPERUSER)
			.withRequest(REQUEST_FILE)
			.withExpectedResponseStatus(CREATED)
			.sendRequest();

		// The same call now goes through
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-1"))
			.withHttpMethod(GET)
			.withHeader(CLIENT_JWT, clientJwt)
			.withExpectedResponseStatus(OK)
			.withExpectedResponseHeader(CONTENT_TYPE, List.of(APPLICATION_JSON_VALUE))
			.withExpectedResponse(RESPONSE_FILE)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test16_getUsersWithoutJwt() {
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-1"))
			.withHttpMethod(GET)
			.withHeader(SENT_BY, SUPERUSER)
			.withExpectedResponseStatus(UNAUTHORIZED)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test17_getUsersWithJwtSignedByAnotherKey() {
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-1"))
			.withHttpMethod(GET)
			.withHeader(CLIENT_JWT, jwt("DOMAIN/loader", OTHER_KEY))
			.withExpectedResponseStatus(UNAUTHORIZED)
			.sendRequestAndVerifyResponse();
	}

	private static String jwt(final String clientId) {
		return jwt(clientId, GATEWAY_KEY);
	}

	private static String jwt(final String clientId, final RSAKey key) {
		try {
			final var claims = new JWTClaimsSet.Builder()
				.subject("not-the-client")
				.claim(ID_CLAIM, clientId)
				.expirationTime(Date.from(Instant.now().plusSeconds(300)))
				.build();
			final var jwt = new SignedJWT(new JWSHeader.Builder(RS256).keyID(KEY_ID).build(), claims);
			jwt.sign(new RSASSASigner(key));
			return jwt.serialize();
		} catch (final JOSEException e) {
			throw new IllegalStateException(e);
		}
	}

	private static RSAKey generateKey() {
		try {
			return new RSAKeyGenerator(2048).keyID(KEY_ID).generate();
		} catch (final JOSEException e) {
			throw new IllegalStateException(e);
		}
	}
}
