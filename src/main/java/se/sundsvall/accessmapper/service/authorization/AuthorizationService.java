package se.sundsvall.accessmapper.service.authorization;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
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
 * Changing it takes a full superuser, with both {@code **} and {@code ACCESS_MAPPER/**} at RW, so that no delegated
 * admin can create admins or superusers.
 * <p>
 * Nobody may change their own user entry or a group they are a member of, as that would give themselves access. The
 * one exception is a full superuser in access-mapper's own namespace: holding all rights already, they can not gain
 * any there.
 * <p>
 * A client may call on behalf of a user, named in {@code X-Sent-By}, where it has access of type {@code delegate}, with
 * the same patterns and levels. Such a call takes both the delegate right of the client and the resource right of the
 * user. Once a client has delegate rights, a call naming a user is never judged by the client's own resource rights, as
 * the user could then get access they do not have. For a client without delegate rights the header is ignored.
 */
@Service
public class AuthorizationService {

	private static final String DENIED_ACCESS = "%s has no %s access to %s";
	private static final String DENIED_DELEGATE = "Client '%s' may not call on behalf of a user for %s access to %s";
	private static final String DENIED_SELF = "%s may not change %s, which gives access to themselves";
	private static final String DENIED_NAMESPACE = "%s has no %s access to any %s in namespace %s";
	private static final String DENIED_OWN_NAMESPACE = "%s may not change %s: only superusers may change namespace %s";
	private static final String NO_CALLER = "Unidentified caller";
	private static final String NO_USER = "Unidentified user named by client '%s'";

	private static final Logger LOG = LoggerFactory.getLogger(AuthorizationService.class);
	private static final String CONTEXT_ATTRIBUTE = AuthorizationService.class.getName() + ".context.";
	private static final String SEPARATOR = "/";
	private static final String ANY = "**";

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

		findNamespaceDenial(context, namespace, kind, required).ifPresent(this::deny);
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

		final var denial = findNamespaceDenial(context, namespace, kind, R);
		if (denial.isPresent()) {
			deny(denial.get());
			return entries;
		}

		final var readable = entries.stream()
			.filter(entry -> findDenial(context, namespace, kind, idOf.apply(entry), R).isEmpty())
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

		findDenial(context, namespace, kind, id, required).ifPresent(this::deny);
	}

	/**
	 * @return why the caller may not access any group or user of the kind in the namespace, empty if it may
	 */
	private Optional<String> findNamespaceDenial(final CallerContext context, final String namespace, final ResourceKind kind, final AccessLevel required) {
		final var path = namespace + SEPARATOR + kind.segment();

		final var delegateDenial = context.delegation()
			.filter(delegation -> !mayPermitAnyOf(delegation.rights(), namespace, path, required))
			.map(delegation -> DENIED_DELEGATE.formatted(delegation.client().userId(), required, path));
		if (delegateDenial.isPresent()) {
			return delegateDenial;
		}
		if (!mayPermitAnyOf(context.access().grants(), namespace, path, required)) {
			return Optional.of(DENIED_NAMESPACE.formatted(describe(context), required, kind.plural(), namespace));
		}
		if (required == RW && isOwnNamespace(namespace) && !isFullSuperuser(context)) {
			return Optional.of(DENIED_OWN_NAMESPACE.formatted(describe(context), path, properties.namespace()));
		}
		return Optional.empty();
	}

	/**
	 * @return why the caller may not access the group or user, empty if it may
	 */
	private Optional<String> findDenial(final CallerContext context, final String namespace, final ResourceKind kind, final String id, final AccessLevel required) {
		final var path = path(namespace, kind, id);

		final var delegateDenial = context.delegation()
			.filter(delegation -> !permits(delegation.rights(), namespace, path, required))
			.map(delegation -> DENIED_DELEGATE.formatted(delegation.client().userId(), required, path));
		if (delegateDenial.isPresent()) {
			return delegateDenial;
		}
		if (!permits(context.access().grants(), namespace, path, required)) {
			return Optional.of(DENIED_ACCESS.formatted(describe(context), required, path));
		}
		if (required != RW) {
			return Optional.empty();
		}
		if (isOwnNamespace(namespace)) {
			// A full superuser holds every right already, so changing their own entry or group gives them nothing new
			return Optional.of(DENIED_OWN_NAMESPACE.formatted(describe(context), path, properties.namespace()))
				.filter(denial -> !isFullSuperuser(context));
		}
		return Optional.of(DENIED_SELF.formatted(describe(context), path))
			.filter(denial -> isSelf(context, kind, id));
	}

	/**
	 * @return true if any of the rights, at the required level, matches the path
	 */
	private boolean permits(final List<Access> rights, final String namespace, final String path, final AccessLevel required) {
		return rights.stream()
			.filter(right -> satisfies(right.getAccessLevel(), required))
			.filter(right -> appliesTo(right.getPattern(), namespace))
			.anyMatch(right -> pathMatcher.match(right.getPattern(), path));
	}

	/**
	 * @return true if any of the rights, at the required level, could match something below the path
	 */
	private boolean mayPermitAnyOf(final List<Access> rights, final String namespace, final String path, final AccessLevel required) {
		return rights.stream()
			.filter(right -> satisfies(right.getAccessLevel(), required))
			.filter(right -> appliesTo(right.getPattern(), namespace))
			.anyMatch(right -> pathMatcher.matchStart(right.getPattern(), path));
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

	/**
	 * RW is enough for everything and R for reading. LR is never enough.
	 */
	private static boolean satisfies(final AccessLevel granted, final AccessLevel required) {
		return granted == RW || (granted == R && required == R);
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
			.or(() -> context.delegation().map(delegation -> NO_USER.formatted(delegation.client().userId())))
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
		final var caller = callerResolver.resolve();
		try {
			return caller.client()
				.map(client -> toCallerContext(municipalityId, caller, client))
				.orElse(CallerContext.UNIDENTIFIED);
		} catch (final RuntimeException e) {
			if (properties.mode() == ENFORCE) {
				throw e;
			}
			// LOG mode must never stop a call, e.g. when Active Directory is down
			final var clientId = sanitizeForLogging(caller.client().map(Principal::userId).orElse(NO_CALLER));
			if (e instanceof ThrowableProblem) {
				// An answer from an integration, such as Active Directory being down
				LOG.warn("Access control (LOG): rights could not be looked up, so the call from '{}' is not checked: {}", clientId, sanitizeForLogging(e.getMessage()));
			} else {
				// Anything else is a bug, which must not pass unnoticed during the rollout
				LOG.error("Access control (LOG): rights could not be looked up, so the call from '{}' is not checked", clientId, e);
			}
			return CallerContext.NOT_LOOKED_UP;
		}
	}

	/**
	 * Decides whose rights the call is judged by: the client's own, or those of the user it names.
	 */
	private CallerContext toCallerContext(final String municipalityId, final Caller caller, final Principal client) {
		final var clientAccess = accessService.getResourceAccess(municipalityId, properties.namespace(), client);

		if (!caller.namesUser() || clientAccess.delegations().isEmpty()) {
			if (caller.namesUser()) {
				LOG.info("X-Sent-By ignored: client '{}' has no delegate rights", sanitizeForLogging(client.userId()));
			}
			return new CallerContext(Optional.of(client), clientAccess, Optional.empty(), true);
		}

		// From here on the client's own resource rights are out of the picture, also when no valid user is named
		final var userAccess = caller.user()
			.map(user -> accessService.getResourceAccess(municipalityId, properties.namespace(), user))
			.orElse(ResourceAccess.NONE);
		return new CallerContext(caller.user(), userAccess, Optional.of(new Delegation(client, clientAccess.delegations())), true);
	}

	/**
	 * @param client the client calling on behalf of a user
	 * @param rights where it may do so
	 */
	private record Delegation(Principal client, List<Access> rights) {
	}

	/**
	 * @param principal  whose rights the call is judged by: the client, or the user it calls on behalf of. Empty if
	 *                   nobody could be identified, who then has no rights
	 * @param access     the rights of the principal
	 * @param delegation the client and its delegate rights, when it calls on behalf of a user
	 * @param lookedUp   false if the rights could not be looked up, which in LOG mode leaves the call unchecked
	 */
	private record CallerContext(Optional<Principal> principal, ResourceAccess access, Optional<Delegation> delegation, boolean lookedUp) {

		private static final CallerContext UNIDENTIFIED = new CallerContext(Optional.empty(), ResourceAccess.NONE, Optional.empty(), true);
		private static final CallerContext NOT_LOOKED_UP = new CallerContext(Optional.empty(), ResourceAccess.NONE, Optional.empty(), false);
	}
}
