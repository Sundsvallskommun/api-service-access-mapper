package se.sundsvall.accessmapper.service;

import java.util.List;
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
import se.sundsvall.accessmapper.api.model.AccessGroup;
import se.sundsvall.accessmapper.api.model.AccessLevel;
import se.sundsvall.accessmapper.api.model.AccessType;
import se.sundsvall.accessmapper.integration.db.AccessGroupRepository;
import se.sundsvall.accessmapper.integration.db.model.AccessEntity;
import se.sundsvall.accessmapper.integration.db.model.AccessGroupEntity;
import se.sundsvall.accessmapper.integration.db.model.AccessTypeEntity;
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
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static se.sundsvall.accessmapper.api.model.AccessLevel.R;
import static se.sundsvall.accessmapper.api.model.AccessLevel.RW;
import static se.sundsvall.accessmapper.service.authorization.ResourceKind.GROUP;
import static se.sundsvall.accessmapper.service.util.SpecificationBuilder.withAccessType;
import static se.sundsvall.accessmapper.service.util.SpecificationBuilder.withMunicipalityId;
import static se.sundsvall.accessmapper.service.util.SpecificationBuilder.withNamespace;

@ExtendWith(MockitoExtension.class)
class AccessGroupServiceTest {

	private static final String NAMESPACE = "namespace";

	private static final String MUNICIPALITY_ID = "municipalityId";

	private static final String ID = "id";

	private static final String GROUP_ID = "groupId";

	private static final String TYPE = "type";

	@Mock
	private AccessGroupRepository accessGroupRepositoryMock;

	@Mock
	private AuthorizationService authorizationServiceMock;

	@InjectMocks
	private AccessGroupService service;

	@Captor
	private ArgumentCaptor<Specification<AccessGroupEntity>> specificationCaptor;

	@Test
	void getAccessGroup() {
		// Arrange
		final var entity = AccessGroupEntity.create()
			.withId(ID)
			.withGroupId(GROUP_ID)
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE)
			.withAccessByType(List.of(AccessTypeEntity
				.create()
				.withType(TYPE)
				.withAccess(List.of(AccessEntity
					.create()
					.withPattern("pattern")
					.withAccessLevel(AccessLevel.LR.name())))));

		when(accessGroupRepositoryMock.findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID))
			.thenReturn(entity);

		// Act
		final var response = service.getAccessGroup(MUNICIPALITY_ID, NAMESPACE, ID);

		// Assert
		assertThat(response).isNotNull();
		assertThat(response.getId()).isEqualTo(ID);
		assertThat(response.getGroupId()).isEqualTo(GROUP_ID);

		verify(accessGroupRepositoryMock).findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID);
		verify(authorizationServiceMock).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, GROUP, R);
		verify(authorizationServiceMock).verifyGroupAccess(MUNICIPALITY_ID, NAMESPACE, GROUP_ID, R);
	}

	@Test
	void getAccessGroupForbidden() {
		// Arrange
		final var entity = AccessGroupEntity.create().withId(ID).withGroupId(GROUP_ID);

		when(accessGroupRepositoryMock.findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID)).thenReturn(entity);
		doThrow(Problem.valueOf(FORBIDDEN, "denied")).when(authorizationServiceMock).verifyGroupAccess(MUNICIPALITY_ID, NAMESPACE, GROUP_ID, R);

		// Act
		final var exception = assertThrows(ThrowableProblem.class, () -> service.getAccessGroup(MUNICIPALITY_ID, NAMESPACE, ID));

		// Assert
		assertThat(exception.getStatus()).isEqualTo(FORBIDDEN);
		verify(accessGroupRepositoryMock).findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID);
		verify(authorizationServiceMock).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, GROUP, R);
		verify(authorizationServiceMock).verifyGroupAccess(MUNICIPALITY_ID, NAMESPACE, GROUP_ID, R);
	}

	@Test
	void getAccessGroupNotFound() {

		when(accessGroupRepositoryMock.findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID))
			.thenReturn(null);

		// Act
		final var exception = assertThrows(ThrowableProblem.class,
			() -> service.getAccessGroup(MUNICIPALITY_ID, NAMESPACE, ID));

		// Assert
		assertThat(exception.getStatus()).isEqualTo(NOT_FOUND);
		assertThat(exception.getTitle()).isEqualTo(NOT_FOUND.getReasonPhrase());
		assertThat(exception.getMessage()).isEqualTo("Not Found: Access group not found for municipalityId: municipalityId, namespace: namespace, id: id.");

		verify(accessGroupRepositoryMock).findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID);
		verify(authorizationServiceMock).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, GROUP, R);
	}

	@Test
	void getAccessGroupsWithMatches() {
		// Arrange
		final var entity1 = AccessGroupEntity.create()
			.withGroupId("group1")
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE)
			.withAccessByType(List.of(AccessTypeEntity
				.create()
				.withType(TYPE)
				.withAccess(List.of(AccessEntity
					.create()
					.withPattern("pattern")
					.withAccessLevel(AccessLevel.LR.name())))));
		final var entity2 = AccessGroupEntity.create()
			.withGroupId("group2")
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE)
			.withAccessByType(List.of(AccessTypeEntity
				.create()
				.withType(TYPE)
				.withAccess(List.of(AccessEntity
					.create()
					.withPattern("pattern")
					.withAccessLevel(AccessLevel.LR.name())))));

		when(accessGroupRepositoryMock.findAll(ArgumentMatchers.<Specification<AccessGroupEntity>>any()))
			.thenReturn(List.of(entity1, entity2));
		when(authorizationServiceMock.filterReadable(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(GROUP), anyList(), any()))
			.thenAnswer(invocation -> List.of((AccessGroup) invocation.<List<?>>getArgument(3).getFirst()));

		// Act
		final var response = service.getAccessGroups(MUNICIPALITY_ID, NAMESPACE, TYPE);

		// Assert
		assertThat(response).isNotNull().hasSize(1);
		assertThat(response.getFirst().getGroupId()).isEqualTo("group1");

		verify(authorizationServiceMock).filterReadable(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(GROUP), anyList(), any());
		verify(accessGroupRepositoryMock).findAll(specificationCaptor.capture());
		assertThat(specificationCaptor.getValue()).usingRecursiveComparison().isEqualTo(withMunicipalityId(MUNICIPALITY_ID).and(withNamespace(NAMESPACE)).and(withAccessType(TYPE)));
	}

	@Test
	void getAccessGroupsWithoutMatches() {

		when(accessGroupRepositoryMock.findAll(ArgumentMatchers.<Specification<AccessGroupEntity>>any()))
			.thenReturn(List.of());
		when(authorizationServiceMock.filterReadable(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(GROUP), anyList(), any()))
			.thenAnswer(invocation -> invocation.getArgument(3));

		// Act
		final var response = service.getAccessGroups(MUNICIPALITY_ID, NAMESPACE, TYPE);

		// Assert
		assertThat(response).isNotNull().isEmpty();

		verify(authorizationServiceMock).filterReadable(eq(MUNICIPALITY_ID), eq(NAMESPACE), eq(GROUP), anyList(), any());
		verify(accessGroupRepositoryMock).findAll(specificationCaptor.capture());
		assertThat(specificationCaptor.getValue()).usingRecursiveComparison().isEqualTo(withMunicipalityId(MUNICIPALITY_ID).and(withNamespace(NAMESPACE)).and(withAccessType(TYPE)));
	}

	@Test
	void createAccessGroup() {
		// Arrange
		final var accessGroup = AccessGroup.create().withGroupId(GROUP_ID)
			.withAccessByType(List.of(AccessType
				.create()
				.withType(TYPE)
				.withAccess(List.of(Access
					.create()
					.withPattern("pattern")
					.withAccessLevel(AccessLevel.RW)))));

		final var entity = AccessGroupEntity.create()
			.withGroupId(GROUP_ID)
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE);

		when(accessGroupRepositoryMock.existsByMunicipalityIdAndNamespaceAndGroupId(MUNICIPALITY_ID, NAMESPACE, GROUP_ID)).thenReturn(false);
		when(accessGroupRepositoryMock.save(any(AccessGroupEntity.class))).thenReturn(entity);

		// Act
		service.createAccessGroup(MUNICIPALITY_ID, NAMESPACE, accessGroup);

		// Assert
		verify(authorizationServiceMock).verifyGroupAccess(MUNICIPALITY_ID, NAMESPACE, GROUP_ID, RW);
		verify(accessGroupRepositoryMock).existsByMunicipalityIdAndNamespaceAndGroupId(MUNICIPALITY_ID, NAMESPACE, GROUP_ID);
		verify(accessGroupRepositoryMock).save(any(AccessGroupEntity.class));
	}

	@Test
	void createAccessGroupForbidden() {
		// Arrange
		final var accessGroup = AccessGroup.create().withGroupId(GROUP_ID);
		doThrow(Problem.valueOf(FORBIDDEN, "denied")).when(authorizationServiceMock).verifyGroupAccess(MUNICIPALITY_ID, NAMESPACE, GROUP_ID, RW);

		// Act
		final var exception = assertThrows(ThrowableProblem.class, () -> service.createAccessGroup(MUNICIPALITY_ID, NAMESPACE, accessGroup));

		// Assert
		assertThat(exception.getStatus()).isEqualTo(FORBIDDEN);
		verify(authorizationServiceMock).verifyGroupAccess(MUNICIPALITY_ID, NAMESPACE, GROUP_ID, RW);
	}

	@Test
	void createAccessGroupWithExistingId() {
		// Arrange
		when(accessGroupRepositoryMock.existsByMunicipalityIdAndNamespaceAndGroupId(MUNICIPALITY_ID, NAMESPACE, GROUP_ID))
			.thenReturn(true);
		final var accessGroup = AccessGroup.create().withGroupId(GROUP_ID);

		// Act
		final var exception = assertThrows(ThrowableProblem.class,
			() -> service.createAccessGroup(MUNICIPALITY_ID, NAMESPACE, accessGroup));

		// Assert
		assertThat(exception.getStatus()).isEqualTo(CONFLICT);
		assertThat(exception.getTitle()).isEqualTo(CONFLICT.getReasonPhrase());
		assertThat(exception.getMessage()).isEqualTo("Conflict: Access group already exists for municipalityId: municipalityId, namespace: namespace, groupId: groupId.");

		verify(authorizationServiceMock).verifyGroupAccess(MUNICIPALITY_ID, NAMESPACE, GROUP_ID, RW);
	}

	@Test
	void updateExistingAccessGroup() {
		// Arrange
		final var accessGroup = AccessGroup.create().withGroupId(GROUP_ID)
			.withAccessByType(List.of(AccessType
				.create()
				.withType(TYPE)
				.withAccess(List.of(Access
					.create()
					.withPattern("pattern")
					.withAccessLevel(AccessLevel.RW)))));
		final var existingEntity = AccessGroupEntity.create()
			.withId(ID)
			.withGroupId(GROUP_ID)
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE)
			.withAccessByType(List.of(AccessTypeEntity
				.create()
				.withType(TYPE)
				.withAccess(List.of(AccessEntity
					.create()
					.withPattern("pattern")
					.withAccessLevel(AccessLevel.LR.name())))));

		when(accessGroupRepositoryMock.findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID))
			.thenReturn(existingEntity);
		when(accessGroupRepositoryMock.save(any(AccessGroupEntity.class))).thenReturn(existingEntity);

		// Act
		service.updateAccessGroup(MUNICIPALITY_ID, NAMESPACE, ID, accessGroup);

		// Assert
		verify(accessGroupRepositoryMock).findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID);
		verify(authorizationServiceMock).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, GROUP, RW);
		verify(authorizationServiceMock).verifyGroupAccess(MUNICIPALITY_ID, NAMESPACE, GROUP_ID, RW);
		verify(accessGroupRepositoryMock).save(any(AccessGroupEntity.class));
	}

	@Test
	void updateAccessGroupWithChangedGroupId() {
		// Arrange
		final var newGroupId = "newGroupId";
		final var accessGroup = AccessGroup.create().withGroupId(newGroupId);
		final var existingEntity = AccessGroupEntity.create().withId(ID).withGroupId(GROUP_ID);

		when(accessGroupRepositoryMock.findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID)).thenReturn(existingEntity);

		// Act
		service.updateAccessGroup(MUNICIPALITY_ID, NAMESPACE, ID, accessGroup);

		// Assert
		verify(accessGroupRepositoryMock).findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID);
		verify(authorizationServiceMock).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, GROUP, RW);
		verify(authorizationServiceMock).verifyGroupAccess(MUNICIPALITY_ID, NAMESPACE, GROUP_ID, RW);
		verify(authorizationServiceMock).verifyGroupAccess(MUNICIPALITY_ID, NAMESPACE, newGroupId, RW);
		verify(accessGroupRepositoryMock).save(any(AccessGroupEntity.class));
	}

	@Test
	void updateNonExistingAccessGroup() {
		// Arrange
		final var accessGroup = AccessGroup.create().withGroupId(GROUP_ID);

		when(accessGroupRepositoryMock.findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID))
			.thenReturn(null);

		// Act
		final var exception = assertThrows(ThrowableProblem.class,
			() -> service.updateAccessGroup(MUNICIPALITY_ID, NAMESPACE, ID, accessGroup));

		// Assert
		assertThat(exception.getStatus()).isEqualTo(NOT_FOUND);
		assertThat(exception.getTitle()).isEqualTo(NOT_FOUND.getReasonPhrase());
		assertThat(exception.getMessage()).isEqualTo("Not Found: Access group not found for municipalityId: municipalityId, namespace: namespace, id: id.");

		verify(accessGroupRepositoryMock).findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID);
		verify(authorizationServiceMock).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, GROUP, RW);
	}

	@Test
	void deleteExistingAccessGroup() {
		// Arrange
		final var entity = AccessGroupEntity.create()
			.withId(ID)
			.withGroupId(GROUP_ID)
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE);

		when(accessGroupRepositoryMock.findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID))
			.thenReturn(entity);

		// Act
		service.deleteAccessGroup(MUNICIPALITY_ID, NAMESPACE, ID);

		// Assert
		verify(accessGroupRepositoryMock).findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID);
		verify(authorizationServiceMock).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, GROUP, RW);
		verify(authorizationServiceMock).verifyGroupAccess(MUNICIPALITY_ID, NAMESPACE, GROUP_ID, RW);
		verify(accessGroupRepositoryMock).delete(entity);
	}

	@Test
	void deleteNonExistingAccessGroup() {

		when(accessGroupRepositoryMock.findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID))
			.thenReturn(null);

		// Act
		final var exception = assertThrows(ThrowableProblem.class,
			() -> service.deleteAccessGroup(MUNICIPALITY_ID, NAMESPACE, ID));

		// Assert
		assertThat(exception.getStatus()).isEqualTo(NOT_FOUND);
		assertThat(exception.getTitle()).isEqualTo(NOT_FOUND.getReasonPhrase());
		assertThat(exception.getMessage()).isEqualTo("Not Found: Access group not found for municipalityId: municipalityId, namespace: namespace, id: id.");

		verify(accessGroupRepositoryMock).findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID);
		verify(authorizationServiceMock).verifyNamespaceAccess(MUNICIPALITY_ID, NAMESPACE, GROUP, RW);
	}

	@Test
	void getAccessGroupEntity() {
		// Arrange
		final var entity = AccessGroupEntity.create()
			.withId(ID)
			.withGroupId(GROUP_ID)
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE);

		when(accessGroupRepositoryMock.findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID))
			.thenReturn(entity);

		// Act
		final var response = service.getAccessGroupEntity(MUNICIPALITY_ID, NAMESPACE, ID);

		// Assert
		assertThat(response).isNotNull();
		assertThat(response.getId()).isEqualTo(ID);
		assertThat(response.getGroupId()).isEqualTo(GROUP_ID);
		assertThat(response.getMunicipalityId()).isEqualTo(MUNICIPALITY_ID);
		assertThat(response.getNamespace()).isEqualTo(NAMESPACE);

		verify(accessGroupRepositoryMock).findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID);
	}

	@Test
	void getAccessGroupEntityNotFound() {

		// Arrange
		when(accessGroupRepositoryMock.findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID))
			.thenReturn(null);

		// Act
		final var exception = assertThrows(ThrowableProblem.class,
			() -> service.getAccessGroupEntity(MUNICIPALITY_ID, NAMESPACE, ID));

		// Assert
		assertThat(exception.getStatus()).isEqualTo(NOT_FOUND);
		assertThat(exception.getTitle()).isEqualTo(NOT_FOUND.getReasonPhrase());
		assertThat(exception.getMessage()).isEqualTo("Not Found: Access group not found for municipalityId: municipalityId, namespace: namespace, id: id.");

		verify(accessGroupRepositoryMock).findByMunicipalityIdAndNamespaceAndId(MUNICIPALITY_ID, NAMESPACE, ID);
	}

	@AfterEach
	void verifyNoMoreInteractionsOnMocks() {
		verifyNoMoreInteractions(accessGroupRepositoryMock, authorizationServiceMock);
	}
}
