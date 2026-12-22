package se.sundsvall.accessmapper.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import static org.springframework.util.StringUtils.hasText;
import static se.sundsvall.accessmapper.configuration.AuthorizationProperties.Mode.ENFORCE;
import static se.sundsvall.accessmapper.configuration.AuthorizationProperties.Mode.LOG;

/**
 * Settings for the access control of the access configuration endpoints.
 *
 * @param mode      OFF: no control. LOG: calls that would be denied are logged but let through. ENFORCE: they are
 *                  denied with 403 and logged
 * @param namespace the namespace holding access-mapper's own rights (type {@code resource}). Used by no other service
 * @param client    how the calling system is identified
 */
@ConfigurationProperties("authorization")
public record AuthorizationProperties(
	@DefaultValue("OFF") Mode mode,
	@DefaultValue("ACCESS_MAPPER") String namespace,
	@DefaultValue Client client) {

	private static final String HEADER_NAME_MISSING = "authorization.client.header-name must be set when authorization.mode is %s: it names the header holding the JWT that identifies the calling system";

	public AuthorizationProperties {
		if ((mode == LOG || mode == ENFORCE) && !hasText(client.headerName())) {
			throw new IllegalArgumentException(HEADER_NAME_MISSING.formatted(mode));
		}
	}

	public enum Mode {
		OFF,
		LOG,
		ENFORCE
	}

	/**
	 * @param headerName the header holding the JWT that identifies the calling system. Required unless mode is OFF. It
	 *                   must be one of the headers verified by dept44
	 *                   ({@code dept44.jwt-verification.verifiers.*.header-name}), otherwise it is not trusted
	 * @param idClaim    the claim holding the id of the calling system, used unchanged. Default {@code sub}
	 */
	public record Client(
		String headerName,
		@DefaultValue("sub") String idClaim) {
	}
}
