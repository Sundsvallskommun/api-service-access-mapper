package se.sundsvall.accessmapper.service.authorization;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import se.sundsvall.accessmapper.api.model.Access;
import se.sundsvall.accessmapper.api.model.AccessLevel;
import se.sundsvall.accessmapper.configuration.AuthorizationProperties;
import se.sundsvall.accessmapper.service.AccessService;
import se.sundsvall.dept44.problem.Problem;
import se.sundsvall.dept44.problem.ThrowableProblem;

import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.web.context.request.RequestAttributes.SCOPE_REQUEST;
import static se.sundsvall.accessmapper.api.model.AccessLevel.R;
import static se.sundsvall.accessmapper.api.model.AccessLevel.RW;
import static se.sundsvall.accessmapper.configuration.AuthorizationProperties.Mode.ENFORCE;
import static se.sundsvall.accessmapper.configuration.AuthorizationProperties.Mode.OFF;
import static se.sundsvall.accessmapper.service.authorization.ResourceKind.GROUP;
import static se.sundsvall.accessmapper.service.authorization.ResourceKind.USER;
import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;

/**
 * Decides who may read and change the access configuration.
 * <p>
 * Rights are access of type {@code resource} in access-mapper's own namespace. A pattern names the namespace and the
 * groups or users that may be administered, e.g. {@code <namespace>/group/<groupId>} or {@code <namespace>/user/**},
 * and the level says read (R) or read and write (RW). An admin of a namespace may only change that namespace.
 * <p>
 * Reading access-mapper's own namespace takes a pattern that names it explicitly, so {@code **} does not reach it.
 * Changing it takes a full superuser, with both {@code **} and {@code access-mapper/**} at RW, so that no delegated
 * admin can create admins or superusers.
 * <p>
 * Nobody may change their own user entry or a group they are a member of, as that would give themselves access. The
 * one exception is a full superuser in access-mapper's own namespace: holding all rights already, they can not gain
 * any there.
 */
@Service
public class AuthorizationService {

	private static final String DENIED_ACCESS = "%s has no %s access to %s";
	private static final String DENIED_SELF = "%s may not change %s, which gives access to themselves";
	private static final String DENIED_NAMESPACE = "%s has no %s access to any %s in namespace %s";
	private static final String DENIED_OWN_NAMESPACE = "%s may not change %s: only superusers may change namespace %s";
	private static final String NO_CALLER = "Unidentified caller";

	private static final Logger LOG = LoggerFactory.getLogger(AuthorizationService.class);
	private static final String CONTEXT_ATTRIBUTE = AuthorizationService.class.getName() + ".context.";
	private static final String SEPARATOR = "/";
	private static final String ANY = "**";
	private static final Set<AccessLevel> ADMIN_LEVELS = Set.of(R, RW);

	private final AuthorizationProperties properties;
	private final CallerResolver callerResolver;
	private final AccessService accessService;
	private final AntPathMatcher pathMatcher;

	public AuthorizationService(final AuthorizationProperties properties, final CallerResolver callerResolver, final AccessService accessService) {
		this.properties = properties;
		this.callerResolver = callerResolver;
		this.accessService = accessService;
		this.pathMatcher = new AntPathMatcher();
		this.pathMatcher.setCaseSensitive(false);
	}

	/**
	 * Verifies that the caller may access an access group.
	 *
	 * @param municipalityId the municipality
	 * @param namespace      the namespace of the group
	 * @param groupId        the AD group GUID of the group (not the id of the entry)
	 * @param required       R to read, RW to change
	 */
	public void verifyGroupAccess(final String municipalityId, final String namespace, final String groupId, final AccessLevel required) {
		verifyAccess(municipalityId, namespace, GROUP, groupId, required);
	}

	/**
	 * Verifies that the caller may access an access user.
	 *
	 * @param municipalityId the municipality
	 * @param namespace      the namespace of the user
	 * @param userId         the user id of the user (not the id of the entry)
	 * @param required       R to read, RW to change
	 */
	public void verifyUserAccess(final String municipalityId, final String namespace, final String userId, final AccessLevel required) {
		verifyAccess(municipalityId, namespace, USER, userId, required);
	}

	/**
	 * Verifies that the caller may access some groups or users of a namespace at all. Done before an entry is looked up,
	 * so that a caller without rights in the namespace gets 403 rather than learning which entries exist.
	 *
	 * @param municipalityId the municipality
	 * @param namespace      the namespace
	 * @param kind           groups or users
	 * @param required       R to read, RW to change
	 */
	public void verifyNamespaceAccess(final String municipalityId, final String namespace, final ResourceKind kind, final AccessLevel required) {
		if (properties.mode() == OFF) {
			return;
		}

		final var context = callerContext(municipalityId);
		if (!context.lookedUp()) {
			return;
		}

		if (context.principal().isEmpty() || !mayAccessAnyOf(context, namespace, kind, required)) {
			deny(DENIED_NAMESPACE.formatted(describe(context), required, kind.plural(), namespace));
			return;
		}

		if (required == RW && isOwnNamespace(namespace) && !isFullSuperuser(context)) {
			deny(DENIED_OWN_NAMESPACE.formatted(describe(context), namespace + SEPARATOR + kind.segment(), properties.namespace()));
		}
	}

	/**
	 * Keeps the entries of a list the caller may read. Denies the whole list if the caller may read nothing of the kind in
	 * the namespace. In LOG mode nothing is removed, only logged.
	 *
	 * @param  municipalityId the municipality
	 * @param  namespace      the namespace of the entries
	 * @param  kind           groups or users
	 * @param  entries        the entries
	 * @param  idOf           the group id or user id of an entry
	 * @return                the entries the caller may read
	 */
	public <T> List<T> filterReadable(final String municipalityId, final String namespace, final ResourceKind kind, final List<T> entries, final Function<T, String> idOf) {
		if (properties.mode() == OFF) {
			return entries;
		}

		final var context = callerContext(municipalityId);
		if (!context.lookedUp()) {
			return entries;
		}
		if (context.principal().isEmpty() || !mayAccessAnyOf(context, namespace, kind, R)) {
			deny(DENIED_NAMESPACE.formatted(describe(context), R, kind.plural(), namespace));
			return entries;
		}

		final var readable = entries.stream()
			.filter(entry -> grantedLevel(context, namespace, path(namespace, kind, idOf.apply(entry))).isPresent())
			.toList();

		if (readable.size() == entries.size() || properties.mode() == ENFORCE) {
			return readable;
		}

		LOG.warn("Access control (LOG): would hide {} of {} {} in namespace {} from {}", entries.size() - readable.size(), entries.size(), kind.plural(),
			sanitizeForLogging(namespace), sanitizeForLogging(describe(context)));
		return entries;
	}

	private void verifyAccess(final String municipalityId, final String namespace, final ResourceKind kind, final String id, final AccessLevel required) {
		if (properties.mode() == OFF) {
			return;
		}

		final var context = callerContext(municipalityId);
		if (!context.lookedUp()) {
			return;
		}

		final var path = path(namespace, kind, id);

		final var permitted = context.principal().isPresent() && grantedLevel(context, namespace, path)
			.filter(granted -> satisfies(granted, required))
			.isPresent();
		if (!permitted) {
			deny(DENIED_ACCESS.formatted(describe(context), required, path));
			return;
		}

		if (required != RW) {
			return;
		}

		if (isOwnNamespace(namespace)) {
			// A full superuser holds every right already, so changing their own entry or group gives them nothing new
			if (!isFullSuperuser(context)) {
				deny(DENIED_OWN_NAMESPACE.formatted(describe(context), path, properties.namespace()));
			}
			return;
		}

		if (isSelf(context, kind, id)) {
			deny(DENIED_SELF.formatted(describe(context), path));
		}
	}

	/**
	 * @return true if any pattern of the required level could match a group or user of the kind in the namespace
	 */
	private boolean mayAccessAnyOf(final CallerContext context, final String namespace, final ResourceKind kind, final AccessLevel required) {
		final var path = namespace + SEPARATOR + kind.segment();
		return context.access().grants().stream()
			.filter(access -> ADMIN_LEVELS.contains(access.getAccessLevel()))
			.filter(access -> satisfies(access.getAccessLevel(), required))
			.filter(access -> appliesTo(access.getPattern(), namespace))
			.anyMatch(access -> pathMatcher.matchStart(access.getPattern(), path));
	}

	/**
	 * @return the most permissive level of the patterns matching the path, LR not counting as a right
	 */
	private Optional<AccessLevel> grantedLevel(final CallerContext context, final String namespace, final String path) {
		return context.access().grants().stream()
			.filter(access -> ADMIN_LEVELS.contains(access.getAccessLevel()))
			.filter(access -> appliesTo(access.getPattern(), namespace))
			.filter(access -> pathMatcher.match(access.getPattern(), path))
			.map(Access::getAccessLevel)
			.max(Comparator.comparing(level -> level == RW));
	}

	/**
	 * A pattern only reaches access-mapper's own namespace if it names it explicitly.
	 */
	private boolean appliesTo(final String pattern, final String namespace) {
		return !isOwnNamespace(namespace) || properties.namespace().equalsIgnoreCase(pattern.split(SEPARATOR, 2)[0]);
	}

	private boolean isOwnNamespace(final String namespace) {
		return properties.namespace().equalsIgnoreCase(namespace);
	}

	private static boolean satisfies(final AccessLevel granted, final AccessLevel required) {
		return granted == RW || granted == required;
	}

	private static boolean isSelf(final CallerContext context, final ResourceKind kind, final String id) {
		return switch (kind) {
			case USER -> context.principal().map(Principal::userId).filter(userId -> userId.equalsIgnoreCase(id)).isPresent();
			case GROUP -> context.access().adGroupIds().stream().anyMatch(groupId -> groupId.equalsIgnoreCase(id));
		};
	}

	private boolean isFullSuperuser(final CallerContext context) {
		return hasLiteralGrant(context, ANY) && hasLiteralGrant(context, properties.namespace() + SEPARATOR + ANY);
	}

	private static boolean hasLiteralGrant(final CallerContext context, final String pattern) {
		return context.access().grants().stream()
			.anyMatch(access -> access.getAccessLevel() == RW && pattern.equalsIgnoreCase(access.getPattern()));
	}

	private void deny(final String message) {
		if (properties.mode() == ENFORCE) {
			LOG.warn("Access control: denied. {}", sanitizeForLogging(message));
			throw Problem.valueOf(FORBIDDEN, message);
		}
		LOG.warn("Access control (LOG): would deny. {}", sanitizeForLogging(message));
	}

	private static String path(final String namespace, final ResourceKind kind, final String id) {
		return String.join(SEPARATOR, namespace, kind.segment(), Objects.toString(id, ""));
	}

	private static String describe(final CallerContext context) {
		return context.principal()
			.map(principal -> "Caller '%s'".formatted(principal.userId()))
			.orElse(NO_CALLER);
	}

	/**
	 * The caller and its rights. Looking them up asks Active Directory, and get, update and delete check up to three
	 * times in one request (the namespace, the entry, a changed id), so the first check of a request looks them up and
	 * keeps them on the request for the others. Outside a request, e.g. in a unit test, they are looked up every time.
	 */
	private CallerContext callerContext(final String municipalityId) {
		return Optional.ofNullable(RequestContextHolder.getRequestAttributes())
			.map(request -> callerContextOfRequest(request, municipalityId))
			.orElseGet(() -> lookUpCallerContext(municipalityId));
	}

	private CallerContext callerContextOfRequest(final RequestAttributes request, final String municipalityId) {
		final var attributeName = CONTEXT_ATTRIBUTE + municipalityId;

		// Kept by an earlier check of this request
		if (request.getAttribute(attributeName, SCOPE_REQUEST) instanceof final CallerContext keptContext) {
			return keptContext;
		}

		// The first check of this request
		final var context = lookUpCallerContext(municipalityId);
		request.setAttribute(attributeName, context, SCOPE_REQUEST);
		return context;
	}

	private CallerContext lookUpCallerContext(final String municipalityId) {
		final var principal = callerResolver.resolve();
		try {
			final var access = principal
				.map(caller -> accessService.getResourceAccess(municipalityId, properties.namespace(), caller))
				.orElse(ResourceAccess.NONE);
			return new CallerContext(principal, access, true);
		} catch (final RuntimeException e) {
			if (properties.mode() == ENFORCE) {
				throw e;
			}
			// LOG mode must never stop a call, e.g. when Active Directory is down
			final var context = new CallerContext(principal, ResourceAccess.NONE, false);
			if (e instanceof ThrowableProblem) {
				// An answer from an integration, such as Active Directory being down
				LOG.warn("Access control (LOG): the rights of {} could not be looked up, so the call is not checked: {}", sanitizeForLogging(describe(context)),
					sanitizeForLogging(e.getMessage()));
			} else {
				// Anything else is a bug, which must not pass unnoticed during the rollout
				LOG.error("Access control (LOG): the rights of {} could not be looked up, so the call is not checked", sanitizeForLogging(describe(context)), e);
			}
			return context;
		}
	}

	/**
	 * @param principal the caller, if identified
	 * @param access    the caller's rights
	 * @param lookedUp  false if the rights could not be looked up, which in LOG mode leaves the call unchecked
	 */
	private record CallerContext(Optional<Principal> principal, ResourceAccess access, boolean lookedUp) {
	}
}
