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
import static se.sundsvall.dept44.support.Identifier.HEADER_NAME;
import static se.sundsvall.dept44.support.Identifier.Type.AD_ACCOUNT;
import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;

/**
 * Tells who is calling: the calling system, and the user it names in {@code X-Sent-By} if any.
 * <p>
 * The calling system is identified by a claim in a JWT, which is only trusted when dept44 has verified it: verification
 * is
 * on, the header is one of its verifiers and no path is excluded from it.
 * <p>
 * This is the one place to change when dept44 exposes a verified caller.
 */
@Component
public class CallerResolver {

	private static final Logger LOG = LoggerFactory.getLogger(CallerResolver.class);
	private static final Pattern AD_ACCOUNT_PATTERN = Pattern.compile("[A-Za-z0-9._-]+");
	// As ValidIdentifier: the database could take an id with other characters, such as é or a trailing space, for another
	// id
	private static final Pattern CLIENT_ID_PATTERN = Pattern.compile("[!-~]+");

	private final AuthorizationProperties properties;
	private final ObjectProvider<JwtVerificationProperties> jwtVerificationProperties;

	public CallerResolver(final AuthorizationProperties properties, final ObjectProvider<JwtVerificationProperties> jwtVerificationProperties) {
		this.properties = properties;
		this.jwtVerificationProperties = jwtVerificationProperties;
	}

	public Caller resolve() {
		return currentRequest()
			.map(this::resolve)
			.orElse(Caller.UNIDENTIFIED);
	}

	private Caller resolve(final HttpServletRequest request) {
		final var sentBy = Optional.ofNullable(request.getHeader(HEADER_NAME));

		return new Caller(clientIdFromJwt(request).map(Principal::client), sentBy.isPresent(), sentBy.flatMap(CallerResolver::fromSentBy));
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

	private Optional<String> clientIdFromJwt(final HttpServletRequest request) {
		final var headerName = properties.client().headerName();
		if (!hasText(headerName) || !isVerifiedByDept44(headerName)) {
			return Optional.empty();
		}

		return Optional.ofNullable(request.getHeader(headerName))
			.filter(jwt -> hasText(jwt))
			.flatMap(this::readClientId);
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

	private Optional<String> readClientId(final String jwt) {
		try {
			return Optional.ofNullable(JWTParser.parse(jwt).getJWTClaimsSet().getStringClaim(properties.client().idClaim()))
				.filter(id -> CLIENT_ID_PATTERN.matcher(id).matches());
		} catch (final ParseException e) {
			LOG.info("The id of the calling system could not be read from the JWT: {}", e.getMessage());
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
