package se.sundsvall.accessmapper.configuration;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings for the access control of the access configuration endpoints.
 *
 * @param mode      OFF: no control. LOG: calls that would be denied are logged but let through. ENFORCE: they are
 *                  denied with 403 and logged
 * @param namespace the namespace holding access-mapper's own rights (type {@code resource}). Used by no other service
 * @param wso2      how the WSO2 user is read from the gateway JWT
 */
@ConfigurationProperties("authorization")
public record AuthorizationProperties(
	@DefaultValue("OFF") Mode mode,
	@DefaultValue("ACCESS_MAPPER") String namespace,
	@DefaultValue Wso2 wso2) {

	public enum Mode {
		OFF,
		LOG,
		ENFORCE
	}

	/**
	 * @param headerName   the header holding the gateway JWT. It must be one of the headers verified by dept44
	 *                     ({@code dept44.jwt-verification.verifiers.*.header-name}), otherwise it is not trusted
	 * @param userClaim    the claim holding the WSO2 user, default {@code sub}
	 * @param trustedUsers the WSO2 users that may name the user they call for in {@code X-Sent-By}. From any other
	 *                     caller the header is ignored, and the caller is judged as itself. {@code *} trusts every
	 *                     caller, also one without a verified JWT: only for environments without a gateway. Default:
	 *                     none
	 */
	public record Wso2(
		String headerName,
		@DefaultValue("sub") String userClaim,
		@DefaultValue List<String> trustedUsers) {

		public static final String ANY_USER = "*";
	}
}
