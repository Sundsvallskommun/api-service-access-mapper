package se.sundsvall.accessmapper.service.authorization;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import se.sundsvall.accessmapper.api.model.Access;
import se.sundsvall.accessmapper.api.model.AccessLevel;
import se.sundsvall.accessmapper.configuration.AuthorizationProperties;
import se.sundsvall.accessmapper.configuration.AuthorizationProperties.Mode;
import se.sundsvall.accessmapper.service.AccessService;
import se.sundsvall.dept44.problem.Problem;
import se.sundsvall.dept44.problem.ThrowableProblem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static se.sundsvall.accessmapper.api.model.AccessLevel.LR;
import static se.sundsvall.accessmapper.api.model.AccessLevel.R;
import static se.sundsvall.accessmapper.api.model.AccessLevel.RW;
import static se.sundsvall.accessmapper.configuration.AuthorizationProperties.Mode.ENFORCE;
import static se.sundsvall.accessmapper.configuration.AuthorizationProperties.Mode.LOG;
import static se.sundsvall.accessmapper.configuration.AuthorizationProperties.Mode.OFF;
import static se.sundsvall.accessmapper.service.authorization.ResourceKind.GROUP;
import static se.sundsvall.accessmapper.service.authorization.ResourceKind.USER;

@ExtendWith(MockitoExtension.class)
class AuthorizationServiceTest {

	private static final String MUNICIPALITY_ID = "2281";
	private static final String OWN_NAMESPACE = "ACCESS_MAPPER";
	private static final String NAMESPACE = "NS";
	private static final String CALLER = "joe01doe";
	private static final Principal CALLER_PRINCIPAL = Principal.adAccount(CALLER);
	private static final Principal CLIENT = Principal.client("DOMAIN/portal");
	private static final Caller NO_USER = new Caller(Optional.of(CLIENT), false, Optional.empty());
	private static final Caller ON_BEHALF_OF_USER = new Caller(Optional.of(CLIENT), true, Optional.of(CALLER_PRINCIPAL));
	private static final String OTHER_USER = "ann01doe";
	private static final String OWN_GROUP = "11111111-1111-1111-1111-111111111111";
	private static final String OTHER_GROUP = "22222222-2222-2222-2222-222222222222";

	@Mock
	private CallerResolver callerResolverMock;

	@Mock
	private AccessService accessServiceMock;

	@AfterEach
	void tearDown() {
		RequestContextHolder.resetRequestAttributes();
		verifyNoMoreInteractions(callerResolverMock, accessServiceMock);
	}

	@Test
	void offDoesNothing() {
		final var service = service(OFF);

		assertThatNoException().isThrownBy(() -> service.verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, OTHER_USER, RW));
		assertThatNoException().isThrownBy(() -> service.verifyGroupAccess(MUNICIPALITY_ID, NAMESPACE, OTHER_GROUP, RW));
		assertThat(service.filterReadable(MUNICIPALITY_ID, NAMESPACE, USER, List.of("a", "b"), id -> id)).containsExactly("a", "b");

		verifyNoInteractions(callerResolverMock, accessServiceMock);
	}

	@Test
	void unidentifiedCallerIsDenied() {
		when(callerResolverMock.resolve()).thenReturn(Caller.UNIDENTIFIED);

		assertForbidden(() -> service(ENFORCE).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, OTHER_USER, R),
			"Unidentified caller has no R access to NS/user/ann01doe");

		verify(callerResolverMock).resolve();
	}

	@ParameterizedTest(name = "{0} {1} on {2} requiring {3}: {4}")
	@CsvSource({
		"NS/user/**,       RW, NS/user/ann01doe, RW, true",
		"NS/user/**,       RW, NS/user/ann01doe, R,  true",
		"NS/user/**,       R,  NS/user/ann01doe, R,  true",
		"NS/user/**,       R,  NS/user/ann01doe, RW, false",
		"NS/user/**,       LR, NS/user/ann01doe, R,  false",
		"NS/user/ann01doe, RW, NS/user/ann01doe, RW, true",
		"NS/user/bob01doe, RW, NS/user/ann01doe, RW, false",
		"ns/USER/*,        RW, NS/user/ann01doe, RW, true",
		"NS/group/**,      RW, NS/user/ann01doe, R,  false",
		"OTHER/**,         RW, NS/user/ann01doe, R,  false",
		"**,               RW, NS/user/ann01doe, RW, true",
		"*/user/**,        RW, NS/user/ann01doe, RW, true",
		"**,               RW, ACCESS_MAPPER/user/ann01doe, R, false",
		"*/user/**,        RW, ACCESS_MAPPER/user/ann01doe, R, false",
		"ACCESS_MAPPER/**, R,  ACCESS_MAPPER/user/ann01doe, R, true",
		"access_mapper/user/**, RW, ACCESS_MAPPER/user/ann01doe, R, true"
	})
	void verifyUserAccess(final String pattern, final AccessLevel level, final String target, final AccessLevel required, final boolean permitted) {
		final var namespace = target.split("/")[0];
		final var userId = target.split("/")[2];
		givenCaller(Set.of(), access(pattern, level));
		final var service = service(ENFORCE);

		if (permitted) {
			assertThatNoException().isThrownBy(() -> service.verifyUserAccess(MUNICIPALITY_ID, namespace, userId, required));
		} else {
			assertForbidden(() -> service.verifyUserAccess(MUNICIPALITY_ID, namespace, userId, required),
				"Caller 'joe01doe' has no %s access to %s".formatted(required, target));
		}
		verifyCallerLookedUp();
	}

	@Test
	void mostPermissiveMatchWins() {
		givenCaller(Set.of(), access("NS/user/**", R), access("NS/user/ann01doe", RW));

		assertThatNoException().isThrownBy(() -> service(ENFORCE).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, OTHER_USER, RW));
		verifyCallerLookedUp();
	}

	@Test
	void verifyGroupAccess() {
		givenCaller(Set.of(OWN_GROUP), access("NS/group/" + OTHER_GROUP, RW));
		final var service = service(ENFORCE);

		assertThatNoException().isThrownBy(() -> service.verifyGroupAccess(MUNICIPALITY_ID, NAMESPACE, OTHER_GROUP, RW));
		assertForbidden(() -> service.verifyGroupAccess(MUNICIPALITY_ID, NAMESPACE, OWN_GROUP, R),
			"Caller 'joe01doe' has no R access to NS/group/" + OWN_GROUP);
		verify(callerResolverMock, times(2)).resolve();
		verify(accessServiceMock, times(2)).getResourceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, CLIENT);
		verify(accessServiceMock, times(2)).getResourceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, CALLER_PRINCIPAL);
	}

	@Test
	void mayNotChangeOwnUser() {
		givenCaller(Set.of(), access("NS/user/**", RW));

		assertForbidden(() -> service(ENFORCE).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, "JOE01DOE", RW),
			"Caller 'joe01doe' may not change NS/user/JOE01DOE, which gives access to themselves");
		verifyCallerLookedUp();
	}

	@Test
	void mayReadOwnUser() {
		givenCaller(Set.of(), access("NS/user/**", RW));

		assertThatNoException().isThrownBy(() -> service(ENFORCE).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, CALLER, R));
		verifyCallerLookedUp();
	}

	@Test
	void mayNotChangeOwnGroup() {
		givenCaller(Set.of(OWN_GROUP), access("NS/group/**", RW));

		assertForbidden(() -> service(ENFORCE).verifyGroupAccess(MUNICIPALITY_ID, NAMESPACE, OWN_GROUP.toUpperCase(), RW),
			"Caller 'joe01doe' may not change NS/group/%s, which gives access to themselves".formatted(OWN_GROUP.toUpperCase()));
		verifyCallerLookedUp();
	}

	@Test
	void superuserMayChangeOwnGroupInOwnNamespace() {
		givenCaller(Set.of(OWN_GROUP), access("**", RW), access("ACCESS_MAPPER/**", RW));

		assertThatNoException().isThrownBy(() -> service(ENFORCE).verifyGroupAccess(MUNICIPALITY_ID, OWN_NAMESPACE, OWN_GROUP, RW));
		verifyCallerLookedUp();
	}

	@Test
	void superuserMayNotChangeOwnGroupInOtherNamespace() {
		givenCaller(Set.of(OWN_GROUP), access("**", RW), access("ACCESS_MAPPER/**", RW));

		assertForbidden(() -> service(ENFORCE).verifyGroupAccess(MUNICIPALITY_ID, NAMESPACE, OWN_GROUP, RW),
			"Caller 'joe01doe' may not change NS/group/%s, which gives access to themselves".formatted(OWN_GROUP));
		verifyCallerLookedUp();
	}

	@Test
	void delegatedAdminMayNotChangeOwnNamespace() {
		givenCaller(Set.of(), access("ACCESS_MAPPER/user/**", RW), access("NS/**", RW));

		assertForbidden(() -> service(ENFORCE).verifyUserAccess(MUNICIPALITY_ID, OWN_NAMESPACE, OTHER_USER, RW),
			"Caller 'joe01doe' may not change ACCESS_MAPPER/user/ann01doe: only superusers may change namespace ACCESS_MAPPER");
		verifyCallerLookedUp();
	}

	@Test
	void adminWithoutFullRightsMayNotChangeOwnNamespace() {
		givenCaller(Set.of(), access("ACCESS_MAPPER/**", RW), access("**", R));

		assertForbidden(() -> service(ENFORCE).verifyGroupAccess(MUNICIPALITY_ID, OWN_NAMESPACE, OTHER_GROUP, RW),
			"Caller 'joe01doe' may not change ACCESS_MAPPER/group/%s: only superusers may change namespace ACCESS_MAPPER".formatted(OTHER_GROUP));
		verifyCallerLookedUp();
	}

	@Test
	void superuserMayChangeOwnNamespace() {
		givenCaller(Set.of(), access("**", RW), access("access_mapper/**", RW));

		assertThatNoException().isThrownBy(() -> service(ENFORCE).verifyUserAccess(MUNICIPALITY_ID, OWN_NAMESPACE, OTHER_USER, RW));
		verifyCallerLookedUp();
	}

	@Test
	void clientMayNotChangeItself() {
		final var principal = Principal.client("access-loader");
		when(callerResolverMock.resolve()).thenReturn(new Caller(Optional.of(principal), false, Optional.empty()));
		when(accessServiceMock.getResourceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, principal))
			.thenReturn(new ResourceAccess(List.of(access("NS/user/**", RW)), List.of(), false, Set.of()));

		assertForbidden(() -> service(ENFORCE).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, "CLIENT:access-loader", RW),
			"Caller 'client:access-loader' may not change NS/user/CLIENT:access-loader, which gives access to themselves");

		verify(callerResolverMock).resolve();
		verify(accessServiceMock).getResourceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, principal);
	}

	@Test
	void logModeLetsDeniedCallsThrough() {
		givenCaller(Set.of(OWN_GROUP), access("NS/user/**", R));
		final var service = service(LOG);

		assertThatNoException().isThrownBy(() -> service.verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, OTHER_USER, RW));
		assertThatNoException().isThrownBy(() -> service.verifyGroupAccess(MUNICIPALITY_ID, NAMESPACE, OWN_GROUP, RW));
		verify(callerResolverMock, times(2)).resolve();
		verify(accessServiceMock, times(2)).getResourceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, CLIENT);
		verify(accessServiceMock, times(2)).getResourceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, CALLER_PRINCIPAL);
	}

	@Test
	void filterReadableKeepsWhatTheCallerMayRead() {
		givenCaller(Set.of(), access("NS/user/ann*", R), access("NS/user/bob01doe", LR));

		final var result = service(ENFORCE).filterReadable(MUNICIPALITY_ID, NAMESPACE, USER, List.of(OTHER_USER, "bob01doe", CALLER), id -> id);

		assertThat(result).containsExactly(OTHER_USER);
		verifyCallerLookedUp();
	}

	@Test
	void filterReadableAllReadable() {
		givenCaller(Set.of(), access("NS/user/**", R));

		final var result = service(LOG).filterReadable(MUNICIPALITY_ID, NAMESPACE, USER, List.of(OTHER_USER, CALLER), id -> id);

		assertThat(result).containsExactly(OTHER_USER, CALLER);
		verifyCallerLookedUp();
	}

	@Test
	void filterReadableInLogModeHidesNothing() {
		givenCaller(Set.of(), access("NS/user/ann*", R));

		final var result = service(LOG).filterReadable(MUNICIPALITY_ID, NAMESPACE, USER, List.of(OTHER_USER, CALLER), id -> id);

		assertThat(result).containsExactly(OTHER_USER, CALLER);
		verifyCallerLookedUp();
	}

	@Test
	void filterReadableWithoutAnyRightInNamespaceIsDenied() {
		givenCaller(Set.of(), access("NS/group/**", RW), access("NS/user/**", LR), access("ACCESS_MAPPER/**", RW));

		assertForbidden(() -> service(ENFORCE).filterReadable(MUNICIPALITY_ID, NAMESPACE, USER, List.of(OTHER_USER), id -> id),
			"Caller 'joe01doe' has no R access to any users in namespace NS");
		verifyCallerLookedUp();
	}

	@Test
	void filterReadableInOwnNamespaceTakesExplicitPattern() {
		givenCaller(Set.of(), access("**", RW));

		assertForbidden(() -> service(ENFORCE).filterReadable(MUNICIPALITY_ID, OWN_NAMESPACE, GROUP, List.of(OTHER_GROUP), id -> id),
			"Caller 'joe01doe' has no R access to any groups in namespace ACCESS_MAPPER");
		verifyCallerLookedUp();
	}

	@Test
	void filterReadableForUnidentifiedCallerInLogModeHidesNothing() {
		when(callerResolverMock.resolve()).thenReturn(Caller.UNIDENTIFIED);

		final var result = service(LOG).filterReadable(MUNICIPALITY_ID, NAMESPACE, USER, List.of(OTHER_USER), id -> id);

		assertThat(result).containsExactly(OTHER_USER);
		verify(callerResolverMock).resolve();
	}

	@Test
	void failedLookupInLogModeLetsCallsThroughUnchecked() {
		givenClientWithFullDelegateRights();
		when(accessServiceMock.getResourceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, CALLER_PRINCIPAL)).thenThrow(Problem.valueOf(BAD_GATEWAY, "AD is down"));
		final var service = service(LOG);

		assertThatNoException().isThrownBy(() -> service.verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, OTHER_USER, RW));
		assertThat(service.filterReadable(MUNICIPALITY_ID, NAMESPACE, USER, List.of(OTHER_USER), id -> id)).containsExactly(OTHER_USER);

		verify(callerResolverMock, times(2)).resolve();
		verify(accessServiceMock, times(2)).getResourceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, CLIENT);
		verify(accessServiceMock, times(2)).getResourceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, CALLER_PRINCIPAL);
	}

	@Test
	void failedLookupInEnforceModeIsPassedOn() {
		givenClientWithFullDelegateRights();
		when(accessServiceMock.getResourceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, CALLER_PRINCIPAL)).thenThrow(Problem.valueOf(BAD_GATEWAY, "AD is down"));

		assertThatThrownBy(() -> service(ENFORCE).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, OTHER_USER, RW))
			.isInstanceOf(ThrowableProblem.class)
			.satisfies(problem -> assertThat(((ThrowableProblem) problem).getStatus()).isEqualTo(BAD_GATEWAY));

		verifyCallerLookedUp();
	}

	@Test
	void verifyNamespaceAccessOff() {
		assertThatNoException().isThrownBy(() -> service(OFF).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, USER, RW));
		verifyNoInteractions(callerResolverMock, accessServiceMock);
	}

	@Test
	void verifyNamespaceAccessWithMatchingRight() {
		givenCaller(Set.of(), access("NS/user/ann*", RW));

		assertThatNoException().isThrownBy(() -> service(ENFORCE).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, USER, RW));
		verifyCallerLookedUp();
	}

	@Test
	void verifyNamespaceAccessWithTooLowLevel() {
		givenCaller(Set.of(), access("NS/user/**", R));

		assertForbidden(() -> service(ENFORCE).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, USER, RW),
			"Caller 'joe01doe' has no RW access to any users in namespace NS");
		verifyCallerLookedUp();
	}

	@Test
	void verifyNamespaceAccessWithoutCaller() {
		when(callerResolverMock.resolve()).thenReturn(Caller.UNIDENTIFIED);

		assertForbidden(() -> service(ENFORCE).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, GROUP, R),
			"Unidentified caller has no R access to any groups in namespace NS");
		verify(callerResolverMock).resolve();
	}

	@Test
	void verifyNamespaceAccessToOwnNamespaceTakesSuperuser() {
		givenCaller(Set.of(), access("ACCESS_MAPPER/**", RW));

		assertForbidden(() -> service(ENFORCE).verifyNamespaceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, USER, RW),
			"Caller 'joe01doe' may not change ACCESS_MAPPER/user: only superusers may change namespace ACCESS_MAPPER");
		verifyCallerLookedUp();
	}

	@Test
	void verifyNamespaceAccessToOwnNamespaceAsSuperuser() {
		givenCaller(Set.of(), access("**", RW), access("ACCESS_MAPPER/**", RW));

		assertThatNoException().isThrownBy(() -> service(ENFORCE).verifyNamespaceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, USER, RW));
		verifyCallerLookedUp();
	}

	@Test
	void verifyNamespaceAccessInLogModeWhenLookupFails() {
		givenClientWithFullDelegateRights();
		when(accessServiceMock.getResourceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, CALLER_PRINCIPAL)).thenThrow(new IllegalStateException("bug"));

		assertThatNoException().isThrownBy(() -> service(LOG).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, USER, RW));
		verifyCallerLookedUp();
	}

	@Test
	void verifyNamespaceAccessInLogModeWhenDenied() {
		givenCaller(Set.of(), access("OTHER/**", RW));

		assertThatNoException().isThrownBy(() -> service(LOG).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, USER, R));
		verifyCallerLookedUp();
	}

	@Test
	void callerIsLookedUpOncePerRequest() {
		RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
		givenCaller(Set.of(), access("NS/user/**", RW));
		final var service = service(ENFORCE);

		service.verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, OTHER_USER, RW);
		service.filterReadable(MUNICIPALITY_ID, NAMESPACE, USER, List.of(OTHER_USER), id -> id);

		verifyCallerLookedUp();
	}

	@Test
	void clientWithoutUserIsJudgedByItsOwnRights() {
		givenClient(NO_USER, List.of(access("NS/user/**", RW)), List.of(access("OTHER/**", RW)));

		assertThatNoException().isThrownBy(() -> service(ENFORCE).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, OTHER_USER, RW));
		verifyOnlyClientLookedUp();
	}

	@Test
	void namedUserIsIgnoredForClientWithoutDelegateRights() {
		givenClient(ON_BEHALF_OF_USER, List.of(access("NS/user/**", RW)), List.of());

		// Judged as the client, whose own entry this is not, so it may be changed
		assertThatNoException().isThrownBy(() -> service(ENFORCE).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, CALLER, RW));
		verifyOnlyClientLookedUp();
	}

	@ParameterizedTest(name = "delegate {0} {1} requiring {2}: {3}")
	@CsvSource({
		"NS/**,            RW, RW, true",
		"NS/**,            R,  R,  true",
		"NS/**,            R,  RW, false",
		"NS/**,            LR, R,  false",
		"NS/user/ann*,     RW, RW, true",
		"NS/user/bob*,     RW, RW, false",
		"NS/group/**,      RW, R,  false",
		"OTHER/**,         RW, R,  false",
		"ACCESS_MAPPER/**, RW, R,  false"
	})
	void callOnBehalfOfUserTakesMatchingDelegateRight(final String pattern, final AccessLevel level, final AccessLevel required, final boolean permitted) {
		// The client's own resource rights must never make up for a missing delegate right
		givenClient(ON_BEHALF_OF_USER, List.of(access("**", RW)), List.of(access(pattern, level)));
		givenUser(Set.of(), access("NS/**", RW));
		final var service = service(ENFORCE);

		if (permitted) {
			assertThatNoException().isThrownBy(() -> service.verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, OTHER_USER, required));
		} else {
			assertForbidden(() -> service.verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, OTHER_USER, required),
				"Client 'client:DOMAIN/portal' may not call on behalf of a user for %s access to NS/user/ann01doe".formatted(required));
		}
		verifyCallerLookedUp();
	}

	@Test
	void callOnBehalfOfUserTakesRightOfTheUser() {
		givenClient(ON_BEHALF_OF_USER, List.of(access("**", RW)), List.of(access("NS/**", RW)));
		givenUser(Set.of(), access("NS/user/**", R));

		assertForbidden(() -> service(ENFORCE).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, OTHER_USER, RW),
			"Caller 'joe01doe' has no RW access to NS/user/ann01doe");
		verifyCallerLookedUp();
	}

	@Test
	void invalidUserIsNotJudgedAsTheClient() {
		givenClient(new Caller(Optional.of(CLIENT), true, Optional.empty()), List.of(access("**", RW)), List.of(access("NS/**", RW)));

		assertForbidden(() -> service(ENFORCE).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, OTHER_USER, R),
			"Unidentified user named by client 'client:DOMAIN/portal' has no R access to NS/user/ann01doe");
		verifyOnlyClientLookedUp();
	}

	@Test
	void delegateRightForEveryNamespaceDoesNotReachOwnNamespace() {
		givenClient(ON_BEHALF_OF_USER, List.of(), List.of(access("**", RW)));
		givenUser(Set.of(), access("**", RW), access("ACCESS_MAPPER/**", RW));

		assertForbidden(() -> service(ENFORCE).verifyNamespaceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, USER, RW),
			"Client 'client:DOMAIN/portal' may not call on behalf of a user for RW access to ACCESS_MAPPER/user");
		verifyCallerLookedUp();
	}

	@Test
	void filterReadableKeepsWhatBothClientAndUserMayRead() {
		givenClient(ON_BEHALF_OF_USER, List.of(access("**", RW)), List.of(access("NS/user/a*", R)));
		givenUser(Set.of(), access("NS/user/*01doe", R));

		final var result = service(ENFORCE).filterReadable(MUNICIPALITY_ID, NAMESPACE, USER, List.of("ann01doe", "ann02doe", "bob01doe"), id -> id);

		assertThat(result).containsExactly("ann01doe");
		verifyCallerLookedUp();
	}

	@Test
	void incompleteDelegateEntryDoesNotFallBackToTheClient() {
		when(callerResolverMock.resolve()).thenReturn(ON_BEHALF_OF_USER);
		when(accessServiceMock.getResourceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, CLIENT)).thenReturn(new ResourceAccess(List.of(access("NS/**", RW)), List.of(), true, Set.of()));
		givenUser(Set.of(), access("NS/**", RW));

		assertForbidden(() -> service(ENFORCE).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, OTHER_USER, RW),
			"Client 'client:DOMAIN/portal' may not call on behalf of a user for RW access to NS/user/ann01doe");
		verifyCallerLookedUp();
	}

	private AuthorizationService service(final Mode mode) {
		return new AuthorizationService(new AuthorizationProperties(mode, OWN_NAMESPACE, new AuthorizationProperties.Client("x-client-jwt", "sub")), callerResolverMock, accessServiceMock);
	}

	private void givenCaller(final Set<String> adGroupIds, final Access... grants) {
		givenClientWithFullDelegateRights();
		givenUser(adGroupIds, grants);
	}

	private void givenClientWithFullDelegateRights() {
		givenClient(ON_BEHALF_OF_USER, List.of(), List.of(access("**", RW), access("ACCESS_MAPPER/**", RW)));
	}

	private void givenClient(final Caller caller, final List<Access> grants, final List<Access> delegations) {
		when(callerResolverMock.resolve()).thenReturn(caller);
		when(accessServiceMock.getResourceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, CLIENT)).thenReturn(new ResourceAccess(grants, delegations, !delegations.isEmpty(), Set.of()));
	}

	private void givenUser(final Set<String> adGroupIds, final Access... grants) {
		when(accessServiceMock.getResourceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, CALLER_PRINCIPAL)).thenReturn(new ResourceAccess(List.of(grants), List.of(), false, adGroupIds));
	}

	private void verifyCallerLookedUp() {
		verifyOnlyClientLookedUp();
		verify(accessServiceMock).getResourceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, CALLER_PRINCIPAL);
	}

	private void verifyOnlyClientLookedUp() {
		verify(callerResolverMock).resolve();
		verify(accessServiceMock).getResourceAccess(MUNICIPALITY_ID, OWN_NAMESPACE, CLIENT);
	}

	private static Access access(final String pattern, final AccessLevel level) {
		return Access.create().withPattern(pattern).withAccessLevel(level);
	}

	private static void assertForbidden(final ThrowingCallable call, final String detail) {
		assertThatThrownBy(call)
			.isInstanceOf(ThrowableProblem.class)
			.satisfies(problem -> {
				assertThat(((ThrowableProblem) problem).getStatus()).isEqualTo(FORBIDDEN);
				assertThat(((ThrowableProblem) problem).getDetail()).isEqualTo(detail);
			});
	}
}
