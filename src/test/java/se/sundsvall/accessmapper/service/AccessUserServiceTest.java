package se.sundsvall.accessmapper.service;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.jpa.domain.Specification;
import se.sundsvall.accessmapper.api.model.Access;
import se.sundsvall.accessmapper.api.model.AccessLevel;
import se.sundsvall.accessmapper.api.model.AccessType;
import se.sundsvall.accessmapper.api.model.AccessUser;
import se.sundsvall.accessmapper.integration.db.AccessUserRepository;
import se.sundsvall.accessmapper.integration.db.model.AccessEntity;
import se.sundsvall.accessmapper.integration.db.model.AccessTypeEntity;
import se.sundsvall.accessmapper.integration.db.model.AccessUserEntity;
import se.sundsvall.accessmapper.service.authorization.AuthorizationService;
import se.sundsvall.dept44.problem.Problem;
import se.sundsvall.dept44.problem.ThrowableProblem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static se.sundsvall.accessmapper.api.model.AccessLevel.R;
import static se.sundsvall.accessmapper.api.model.AccessLevel.RW;
import static se.sundsvall.accessmapper.service.authorization.ResourceKind.USER;
import static se.sundsvall.accessmapper.service.util.SpecificationBuilder.withOrigin;
import static se.sundsvall.accessmapper.service.util.SpecificationBuilder.withPattern;
import static se.sundsvall.accessmapper.service.util.SpecificationBuilder.withUserMunicipalityId;
import static se.sundsvall.accessmapper.service.util.SpecificationBuilder.withUserNamespace;

@ExtendWith(MockitoExtension.class)
class AccessUserServiceTest {

	private static final String NAMESPACE = "namespace";

	private static final String MUNICIPALITY_ID = "municipalityId";

	private static final String ID = "id";

	private static final String USER_ID = "userId";

	private static final String TYPE = "type";

	@Mock
	private AccessUserRepository accessUserRepositoryMock;

	@Mock
	private AuthorizationService authorizationServiceMock;

	@InjectMocks
	private AccessUserService service;

	@Captor
	private ArgumentCaptor<Specification<AccessUserEntity>> specificationCaptor;

	@Test
	void getAccessUsers() {
		// Arrange
		final var entity = AccessUserEntity.create()
			.withId(ID)
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE)
			.withUserId(USER_ID)
			.withAccessByType(List.of(AccessTypeEntity.create()
				.withType(TYPE)
				.withAccess(List.of(AccessEntity.create()
					.withPattern("pattern")
					.withAccessLevel(AccessLevel.LR.name())))));

		when(accessUserRepositoryMock.findAll(ArgumentMatchers.<Specification<AccessUserEntity>>any()))
			.thenReturn(List.of(entity));
		when(authorizationServiceMock.filterReadable(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(USER), anyList(), any()))
			.thenAnswer(invocation -> invocation.getArgument(3));

		// Act
		final var response = service.getAccessUsers(MUNICIPALITY_ID, NAMESPACE, null, null);

		// Assert
		assertThat(response).hasSize(1);
		assertThat(response.getFirst().getId()).isEqualTo(ID);
		assertThat(response.getFirst().getUserId()).isEqualTo(USER_ID);
		assertThat(response.getFirst().getAccessByType()).hasSize(1);

		verify(authorizationServiceMock).filterReadable(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(USER), anyList(), any());
		verify(accessUserRepositoryMock).findAll(specificationCaptor.capture());
		assertThat(specificationCaptor.getValue()).usingRecursiveComparison()
			.isEqualTo(withUserMunicipalityId(MUNICIPALITY_ID).and(withUserNamespace(NAMESPACE)).and(withOrigin(null)).and(withPattern(null)));
	}

	@Test
	void getAccessUsersWithOriginFilter() {
		// Arrange
		final var origin = "MANUAL";
		final var entity = AccessUserEntity.create()
			.withId(ID)
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE)
			.withUserId(USER_ID)
			.withOrigin(origin)
			.withAccessByType(List.of(AccessTypeEntity.create()
				.withType(TYPE)
				.withAccess(List.of(AccessEntity.create()
					.withPattern("pattern")
					.withAccessLevel(AccessLevel.LR.name())))));

		when(accessUserRepositoryMock.findAll(ArgumentMatchers.<Specification<AccessUserEntity>>any()))
			.thenReturn(List.of(entity));
		when(authorizationServiceMock.filterReadable(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(USER), anyList(), any()))
			.thenAnswer(invocation -> invocation.getArgument(3));

		// Act
		final var response = service.getAccessUsers(MUNICIPALITY_ID, NAMESPACE, origin, null);

		// Assert
		assertThat(response).hasSize(1);
		assertThat(response.getFirst().getId()).isEqualTo(ID);
		assertThat(response.getFirst().getUserId()).isEqualTo(USER_ID);
		assertThat(response.getFirst().getOrigin()).isEqualTo(origin);

		verify(authorizationServiceMock).filterReadable(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(USER), anyList(), any());
		verify(accessUserRepositoryMock).findAll(specificationCaptor.capture());
		assertThat(specificationCaptor.getValue()).usingRecursiveComparison()
			.isEqualTo(withUserMunicipalityId(MUNICIPALITY_ID).and(withUserNamespace(NAMESPACE)).and(withOrigin(origin)).and(withPattern(null)));
	}

	@Test
	void getAccessUsersWithPatternFilter() {
		// Arrange
		final var pattern = "A/B/C/D/E";
		final var entity = AccessUserEntity.create()
			.withId(ID)
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE)
			.withUserId(USER_ID)
			.withAccessByType(List.of(AccessTypeEntity.create()
				.withType(TYPE)
				.withAccess(List.of(AccessEntity.create()
					.withPattern(pattern)
					.withAccessLevel(AccessLevel.LR.name())))));

		when(accessUserRepositoryMock.findAll(ArgumentMatchers.<Specification<AccessUserEntity>>any()))
			.thenReturn(List.of(entity));
		when(authorizationServiceMock.filterReadable(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(USER), anyList(), any()))
			.thenAnswer(invocation -> invocation.getArgument(3));

		// Act
		final var response = service.getAccessUsers(MUNICIPALITY_ID, NAMESPACE, null, pattern);

		// Assert
		assertThat(response).hasSize(1);
		assertThat(response.getFirst().getId()).isEqualTo(ID);
		assertThat(response.getFirst().getUserId()).isEqualTo(USER_ID);

		verify(authorizationServiceMock).filterReadable(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(USER), anyList(), any());
		verify(accessUserRepositoryMock).findAll(specificationCaptor.capture());
		assertThat(specificationCaptor.getValue()).usingRecursiveComparison()
			.isEqualTo(withUserMunicipalityId(MUNICIPALITY_ID).and(withUserNamespace(NAMESPACE)).and(withOrigin(null)).and(withPattern(pattern)));
	}

	@Test
	void getAccessUsersEmpty() {
		// Arrange
		when(accessUserRepositoryMock.findAll(ArgumentMatchers.<Specification<AccessUserEntity>>any()))
			.thenReturn(List.of());
		when(authorizationServiceMock.filterReadable(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(USER), anyList(), any()))
			.thenAnswer(invocation -> invocation.getArgument(3));

		// Act
		final var response = service.getAccessUsers(MUNICIPALITY_ID, NAMESPACE, null, null);

		// Assert
		assertThat(response).isEmpty();

		verify(authorizationServiceMock).filterReadable(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(USER), anyList(), any());
		verify(accessUserRepositoryMock).findAll(specificationCaptor.capture());
		assertThat(specificationCaptor.getValue()).usingRecursiveComparison()
			.isEqualTo(withUserMunicipalityId(MUNICIPALITY_ID).and(withUserNamespace(NAMESPACE)).and(withOrigin(null)).and(withPattern(null)));
	}

	@Test
	void getAccessUser() {
		// Arrange
		final var entity = AccessUserEntity.create()
			.withId(ID)
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE)
			.withUserId(USER_ID)
			.withAccessByType(List.of(AccessTypeEntity.create()
				.withType(TYPE)
				.withAccess(List.of(AccessEntity.create()
					.withPattern("pattern")
					.withAccessLevel(AccessLevel.LR.name())))));

		when(accessUserRepositoryMock.findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID))
			.thenReturn(Optional.of(entity));

		// Act
		final var response = service.getAccessUser(MUNICIPALITY_ID, NAMESPACE, ID);

		// Assert
		assertThat(response).isNotNull();
		assertThat(response.getId()).isEqualTo(ID);
		assertThat(response.getUserId()).isEqualTo(USER_ID);
		assertThat(response.getAccessByType()).hasSize(1);

		verify(accessUserRepositoryMock).findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID);
		verify(authorizationServiceMock).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, USER, R);
		verify(authorizationServiceMock).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, USER_ID, R);
	}

	@Test
	void getAccessUserForbidden() {
		// Arrange
		final var entity = AccessUserEntity.create().withId(ID).withUserId(USER_ID);

		when(accessUserRepositoryMock.findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID)).thenReturn(Optional.of(entity));
		doThrow(Problem.valueOf(FORBIDDEN, "denied")).when(authorizationServiceMock).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, USER_ID, R);

		// Act
		final var exception = assertThrows(ThrowableProblem.class, () -> service.getAccessUser(MUNICIPALITY_ID, NAMESPACE, ID));

		// Assert
		assertThat(exception.getStatus()).isEqualTo(FORBIDDEN);
		verify(accessUserRepositoryMock).findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID);
		verify(authorizationServiceMock).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, USER, R);
		verify(authorizationServiceMock).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, USER_ID, R);
	}

	@Test
	void getAccessUserWithoutNamespaceAccess() {
		// Arrange
		doThrow(Problem.valueOf(FORBIDDEN, "denied")).when(authorizationServiceMock).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, USER, R);

		// Act
		final var exception = assertThrows(ThrowableProblem.class, () -> service.getAccessUser(MUNICIPALITY_ID, NAMESPACE, ID));

		// Assert: the entry is never looked up, so the caller can not tell whether it exists
		assertThat(exception.getStatus()).isEqualTo(FORBIDDEN);
		verify(authorizationServiceMock).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, USER, R);
	}

	@Test
	void getAccessUserNotFound() {
		// Arrange
		when(accessUserRepositoryMock.findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID))
			.thenReturn(Optional.empty());

		// Act
		final var exception = assertThrows(ThrowableProblem.class,
			() -> service.getAccessUser(MUNICIPALITY_ID, NAMESPACE, ID));

		// Assert
		assertThat(exception.getStatus()).isEqualTo(NOT_FOUND);
		assertThat(exception.getTitle()).isEqualTo(NOT_FOUND.getReasonPhrase());
		assertThat(exception.getMessage()).isEqualTo("Not Found: Access user not found for municipalityId: municipalityId, namespace: namespace, id: id.");

		verify(accessUserRepositoryMock).findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID);
		verify(authorizationServiceMock).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, USER, R);
	}

	@Test
	void createAccessUser() {
		// Arrange
		final var accessUser = AccessUser.create()
			.withUserId(USER_ID)
			.withAccessByType(List.of(AccessType.create()
				.withType(TYPE)
				.withAccess(List.of(Access.create()
					.withPattern("pattern")
					.withAccessLevel(AccessLevel.RW)))));

		final var savedEntity = AccessUserEntity.create()
			.withId(ID)
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE)
			.withUserId(USER_ID)
			.withAccessByType(List.of(AccessTypeEntity.create()
				.withType(TYPE)
				.withAccess(List.of(AccessEntity.create()
					.withPattern("pattern")
					.withAccessLevel(AccessLevel.RW.name())))));

		when(accessUserRepositoryMock.save(any(AccessUserEntity.class))).thenReturn(savedEntity);

		// Act
		final var response = service.createAccessUser(MUNICIPALITY_ID, NAMESPACE, accessUser);

		// Assert
		assertThat(response).isNotNull();
		assertThat(response.getId()).isEqualTo(ID);
		assertThat(response.getUserId()).isEqualTo(USER_ID);
		assertThat(response.getAccessByType()).hasSize(1);

		verify(authorizationServiceMock).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, USER_ID, RW);
		verify(accessUserRepositoryMock).save(any(AccessUserEntity.class));
	}

	@Test
	void createAccessUserForbidden() {
		// Arrange
		final var accessUser = AccessUser.create().withUserId(USER_ID);
		doThrow(Problem.valueOf(FORBIDDEN, "denied")).when(authorizationServiceMock).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, USER_ID, RW);

		// Act
		final var exception = assertThrows(ThrowableProblem.class, () -> service.createAccessUser(MUNICIPALITY_ID, NAMESPACE, accessUser));

		// Assert
		assertThat(exception.getStatus()).isEqualTo(FORBIDDEN);
		verify(authorizationServiceMock).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, USER_ID, RW);
	}

	@Test
	void updateAccessUser() {
		// Arrange
		final var accessUser = AccessUser.create()
			.withUserId("newUserId")
			.withAccessByType(List.of(AccessType.create()
				.withType(TYPE)
				.withAccess(List.of(Access.create()
					.withPattern("newPattern")
					.withAccessLevel(AccessLevel.RW)))));

		final var existingEntity = AccessUserEntity.create()
			.withId(ID)
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE)
			.withUserId(USER_ID)
			.withAccessByType(new java.util.ArrayList<>(List.of(AccessTypeEntity.create()
				.withType(TYPE)
				.withAccess(List.of(AccessEntity.create()
					.withPattern("pattern")
					.withAccessLevel(AccessLevel.LR.name()))))));

		when(accessUserRepositoryMock.findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID))
			.thenReturn(Optional.of(existingEntity));
		when(accessUserRepositoryMock.save(any(AccessUserEntity.class))).thenReturn(existingEntity);

		// Act
		service.updateAccessUser(MUNICIPALITY_ID, NAMESPACE, ID, accessUser);

		// Assert
		verify(accessUserRepositoryMock).findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID);
		verify(authorizationServiceMock).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, USER, RW);
		verify(authorizationServiceMock).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, USER_ID, RW);
		verify(authorizationServiceMock).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, "newUserId", RW);
		verify(accessUserRepositoryMock).save(any(AccessUserEntity.class));
	}

	@Test
	void updateAccessUserNotFound() {
		// Arrange
		final var accessUser = AccessUser.create()
			.withUserId(USER_ID);

		when(accessUserRepositoryMock.findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID))
			.thenReturn(Optional.empty());

		// Act
		final var exception = assertThrows(ThrowableProblem.class,
			() -> service.updateAccessUser(MUNICIPALITY_ID, NAMESPACE, ID, accessUser));

		// Assert
		assertThat(exception.getStatus()).isEqualTo(NOT_FOUND);
		assertThat(exception.getMessage()).isEqualTo("Not Found: Access user not found for municipalityId: municipalityId, namespace: namespace, id: id.");

		verify(accessUserRepositoryMock).findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID);
		verify(authorizationServiceMock).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, USER, RW);
	}

	@Test
	void deleteAccessUser() {
		// Arrange
		final var entity = AccessUserEntity.create()
			.withId(ID)
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE)
			.withUserId(USER_ID);

		when(accessUserRepositoryMock.findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID))
			.thenReturn(Optional.of(entity));

		// Act
		service.deleteAccessUser(MUNICIPALITY_ID, NAMESPACE, ID);

		// Assert
		verify(accessUserRepositoryMock).findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID);
		verify(authorizationServiceMock).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, USER, RW);
		verify(authorizationServiceMock).verifyUserAccess(MUNICIPALITY_ID, NAMESPACE, USER_ID, RW);
		verify(accessUserRepositoryMock).delete(entity);
	}

	@Test
	void deleteAccessUserNotFound() {
		// Arrange
		when(accessUserRepositoryMock.findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID))
			.thenReturn(Optional.empty());

		// Act
		final var exception = assertThrows(ThrowableProblem.class,
			() -> service.deleteAccessUser(MUNICIPALITY_ID, NAMESPACE, ID));

		// Assert
		assertThat(exception.getStatus()).isEqualTo(NOT_FOUND);
		assertThat(exception.getMessage()).isEqualTo("Not Found: Access user not found for municipalityId: municipalityId, namespace: namespace, id: id.");

		verify(accessUserRepositoryMock).findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID);
		verify(authorizationServiceMock).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, USER, RW);
	}

	@AfterEach
	void verifyNoMoreInteractionsOnMocks() {
		verifyNoMoreInteractions(accessUserRepositoryMock, authorizationServiceMock);
	}
}
