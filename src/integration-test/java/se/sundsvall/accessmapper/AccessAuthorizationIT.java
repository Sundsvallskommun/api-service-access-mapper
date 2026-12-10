package se.sundsvall.accessmapper;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.jdbc.Sql;
import se.sundsvall.dept44.test.AbstractAppTest;
import se.sundsvall.dept44.test.annotation.wiremock.WireMockAppTestSuite;

import static org.springframework.http.HttpHeaders.CONTENT_TYPE;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpStatus.CREATED;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NO_CONTENT;
import static org.springframework.http.HttpStatus.OK;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

/**
 * Access control with {@code authorization.mode=ENFORCE}. See testdata-authorization-it.sql for the rights:
 * <ul>
 * <li>admin01 may change the users and read the groups of NAMESPACE-1</li>
 * <li>super01 is a member of the superuser AD group, which has {@code **} and {@code ACCESS_MAPPER/**}</li>
 * </ul>
 */
@WireMockAppTestSuite(files = "classpath:/AccessAuthorizationIT/", classes = Application.class)
@TestPropertySource(properties = {
	"authorization.mode=ENFORCE",
	// No gateway JWT in the test, so every caller may name its user in X-Sent-By
	"authorization.wso2.trusted-users=*"
})
@Sql({
	"/db/scripts/truncate.sql",
	"/db/scripts/testdata-authorization-it.sql"
})
class AccessAuthorizationIT extends AbstractAppTest {

	private static final String SENT_BY = "X-Sent-By";
	private static final String NAMESPACE_ADMIN = "admin01; type=adAccount";
	private static final String SUPERUSER = "super01; type=adAccount";
	private static final String USER_PATH = "/2281/%s/access-config/user";
	private static final String GROUP_PATH = "/2281/%s/access-config/group";
	private static final String REQUEST_FILE = "request.json";
	private static final String RESPONSE_FILE = "response.json";

	@Test
	void test01_getUsersAsNamespaceAdmin() {
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-1"))
			.withHttpMethod(GET)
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
			.withHeader(SENT_BY, NAMESPACE_ADMIN)
			.withExpectedResponseStatus(FORBIDDEN)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test03_deleteUserAsNamespaceAdmin() {
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-1") + "/33333333-3333-3333-3333-333333333333")
			.withHttpMethod(DELETE)
			.withHeader(SENT_BY, NAMESPACE_ADMIN)
			.withExpectedResponseStatus(NO_CONTENT)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test04_deleteOwnUser() {
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-1") + "/44444444-4444-4444-4444-444444444444")
			.withHttpMethod(DELETE)
			.withHeader(SENT_BY, NAMESPACE_ADMIN)
			.withExpectedResponseStatus(FORBIDDEN)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test05_createGroupWithReadAccess() {
		setupCall()
			.withServicePath(GROUP_PATH.formatted("NAMESPACE-1"))
			.withHttpMethod(POST)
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
			.withHeader(SENT_BY, SUPERUSER)
			.withRequest(REQUEST_FILE)
			.withExpectedResponseStatus(CREATED)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test08_getUsersWithoutCaller() {
		setupCall()
			.withServicePath(USER_PATH.formatted("NAMESPACE-1"))
			.withHttpMethod(GET)
			.withExpectedResponseStatus(FORBIDDEN)
			.sendRequestAndVerifyResponse();
	}

	@Test
	void test09_lookupIsNotAffected() {
		setupCall()
			.withServicePath("/2281/NAMESPACE-1/access/ad/joe01doe")
			.withHttpMethod(GET)
			.withExpectedResponseStatus(OK)
			.withExpectedResponseHeader(CONTENT_TYPE, List.of(APPLICATION_JSON_VALUE))
			.withExpectedResponse(RESPONSE_FILE)
			.sendRequestAndVerifyResponse();
	}
}
