package se.sundsvall.accessmapper.service.authorization;

import com.nimbusds.jwt.JWTParser;
import jakarta.servlet.http.HttpServletRequest;
import java.text.ParseException;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import se.sundsvall.accessmapper.configuration.AuthorizationProperties;
import se.sundsvall.dept44.jwtverification.JwtVerificationProperties;
import se.sundsvall.dept44.support.Identifier;

import static org.springframework.util.StringUtils.hasText;
import static se.sundsvall.accessmapper.configuration.AuthorizationProperties.Wso2.ANY_USER;
import static se.sundsvall.dept44.support.Identifier.HEADER_NAME;
import static se.sundsvall.dept44.support.Identifier.Type.AD_ACCOUNT;
import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;

/**
 * Tells who is calling.
 * <ol>
 * <li>An {@code X-Sent-By} header of type {@code adAccount} gives an AD user, when the call comes from a trusted WSO2
 * user ({@code authorization.wso2.trusted-users}). Until a verified identity is available, a trusted client may name
 * any
 * user here. From any other caller the header is ignored.</li>
 * <li>Otherwise the WSO2 user of the gateway JWT gives a WSO2 user. The JWT is only trusted when dept44 has verified
 * it: verification is on, the header is one of its verifiers' and no path is excluded from it.</li>
 * <li>Otherwise there is no caller.</li>
 * </ol>
 * This is the one place to change when dept44 exposes a verified caller.
 */
@Component
public class CallerResolver {

	private static final Logger LOG = LoggerFactory.getLogger(CallerResolver.class);
	private static final Pattern AD_ACCOUNT_PATTERN = Pattern.compile("[A-Za-z0-9._-]+");

	private final AuthorizationProperties properties;
	private final ObjectProvider<JwtVerificationProperties> jwtVerificationProperties;

	public CallerResolver(final AuthorizationProperties properties, final ObjectProvider<JwtVerificationProperties> jwtVerificationProperties) {
		this.properties = properties;
		this.jwtVerificationProperties = jwtVerificationProperties;
	}

	public Optional<Principal> resolve() {
		return currentRequest().flatMap(this::resolve);
	}

	private Optional<Principal> resolve(final HttpServletRequest request) {
		final var wso2User = fromGatewayJwt(request);
		final var sentBy = request.getHeader(HEADER_NAME);
		if (hasText(sentBy)) {
			if (mayNameUser(wso2User)) {
				// A call made on behalf of a user is never judged by the rights of the client making it
				return fromSentBy(sentBy);
			}
			LOG.info("Header {} ignored: {} is not trusted to name the user it calls for", HEADER_NAME,
				sanitizeForLogging(wso2User.map(user -> "WSO2 user '%s'".formatted(user)).orElse("an unidentified caller")));
		}
		return wso2User.map(Principal::wso2);
	}

	private boolean mayNameUser(final Optional<String> wso2User) {
		final var trustedUsers = properties.wso2().trustedUsers();
		return trustedUsers.contains(ANY_USER) || wso2User
			.filter(user -> trustedUsers.stream().anyMatch(user::equalsIgnoreCase))
			.isPresent();
	}

	private static Optional<Principal> fromSentBy(final String sentBy) {
		final var principal = Optional.ofNullable(Identifier.parse(sentBy))
			.filter(identifier -> AD_ACCOUNT == identifier.getType())
			.map(Identifier::getValue)
			.filter(value -> AD_ACCOUNT_PATTERN.matcher(value).matches())
			.map(Principal::adAccount);

		if (principal.isEmpty()) {
			LOG.info("Header {} does not name an AD account: '{}'", HEADER_NAME, sanitizeForLogging(sentBy));
		}
		return principal;
	}

	private Optional<String> fromGatewayJwt(final HttpServletRequest request) {
		final var headerName = properties.wso2().headerName();
		if (!hasText(headerName) || !isVerifiedByDept44(headerName)) {
			return Optional.empty();
		}

		return Optional.ofNullable(request.getHeader(headerName))
			.filter(jwt -> hasText(jwt))
			.flatMap(this::readWso2User);
	}

	private boolean isVerifiedByDept44(final String headerName) {
		return Optional.ofNullable(jwtVerificationProperties.getIfAvailable())
			.filter(JwtVerificationProperties::enabled)
			// An excluded path is not verified, and telling which paths are excluded is dept44's business: trust none then
			.filter(verification -> verification.excludedPaths().isEmpty())
			.map(verification -> verification.verifiers().values().stream()
				.anyMatch(verifier -> headerName.equalsIgnoreCase(verifier.headerName()) && verifier.excludedPaths().isEmpty()))
			.orElse(false);
	}

	private Optional<String> readWso2User(final String jwt) {
		try {
			return Optional.ofNullable(JWTParser.parse(jwt).getJWTClaimsSet().getStringClaim(properties.wso2().userClaim()))
				.filter(user -> hasText(user));
		} catch (final ParseException e) {
			LOG.info("The WSO2 user could not be read from the gateway JWT: {}", e.getMessage());
			return Optional.empty();
		}
	}

	private static Optional<HttpServletRequest> currentRequest() {
		return Optional.ofNullable(RequestContextHolder.getRequestAttributes())
			.filter(ServletRequestAttributes.class::isInstance)
			.map(ServletRequestAttributes.class::cast)
			.map(ServletRequestAttributes::getRequest);
	}
}
