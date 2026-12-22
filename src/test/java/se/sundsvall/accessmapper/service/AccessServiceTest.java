package se.sundsvall.accessmapper.service;

import generated.se.sundsvall.activedirectory.OUChildren;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.accessmapper.api.model.Access;
import se.sundsvall.accessmapper.api.model.AccessLevel;
import se.sundsvall.accessmapper.integration.activedirectory.ActiveDirectoryClient;
import se.sundsvall.accessmapper.integration.activedirectory.configuration.ActiveDirectoryProperties;
import se.sundsvall.accessmapper.integration.db.AccessGroupRepository;
import se.sundsvall.accessmapper.integration.db.AccessUserRepository;
import se.sundsvall.accessmapper.integration.db.model.AccessEntity;
import se.sundsvall.accessmapper.integration.db.model.AccessGroupEntity;
import se.sundsvall.accessmapper.integration.db.model.AccessTypeEntity;
import se.sundsvall.accessmapper.integration.db.model.AccessUserEntity;
import se.sundsvall.accessmapper.service.authorization.Principal;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.dept44.exception.ServerProblem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@ExtendWith(MockitoExtension.class)
class AccessServiceTest {

	private static final String DOMAIN = "personal";

	private static final String NAMESPACE = "namespace";

	private static final String MUNICIPALITY_ID = "municipalityId";

	private static final String AD_ID = "adId";

	private static final String TYPE = "type";

	@Mock
	private ActiveDirectoryClient activeDirectoryClientMock;

	@Mock
	private ActiveDirectoryProperties activeDirectoryPropertiesMock;

	@Mock
	private AccessGroupRepository accessGroupRepositoryMock;

	@Mock
	private AccessUserRepository accessUserRepositoryMock;

	@InjectMocks
	private AccessService service;

	@BeforeEach
	void setUp() {
		lenient().when(activeDirectoryPropertiesMock.domain()).thenReturn(DOMAIN);
	}

	@Test
	void getAccessDetailsWithTypeFilter() {
		// Arrange
		final var guid1 = UUID.randomUUID();
		final var guid2 = UUID.randomUUID();
		final var ouChild1 = new OUChildren().guid(guid1);
		final var ouChild2 = new OUChildren().guid(guid2);

		final var entity1 = AccessGroupEntity.create()
			.withGroupId(guid1.toString())
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE)
			.withAccessByType(List.of(AccessTypeEntity
				.create()
				.withType(TYPE)
				.withAccess(List.of(AccessEntity
					.create()
					.withPattern("pattern1")
					.withAccessLevel(AccessLevel.LR.name())))));

		final var entity2 = AccessGroupEntity.create()
			.withGroupId(guid2.toString())
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE)
			.withAccessByType(List.of(AccessTypeEntity
				.create()
				.withType(TYPE)
				.withAccess(List.of(AccessEntity
					.create()
					.withPattern("pattern2")
					.withAccessLevel(AccessLevel.RW.name())))));

		when(activeDirectoryClientMock.getGroupsForUser(MUNICIPALITY_ID, DOMAIN, AD_ID))
			.thenReturn(List.of(ouChild1, ouChild2));
		when(accessGroupRepositoryMock.findByMunicipalityIdAndNamespaceAndGroupId(MUNICIPALITY_ID, NAMESPACE, guid1.toString()))
			.thenReturn(entity1);
		when(accessGroupRepositoryMock.findByMunicipalityIdAndNamespaceAndGroupId(MUNICIPALITY_ID, NAMESPACE, guid2.toString()))
			.thenReturn(entity2);

		// Act
		final var response = service.getAccessDetails(MUNICIPALITY_ID, NAMESPACE, AD_ID, TYPE);

		// Assert
		assertThat(response).isNotNull().hasSize(2);
		assertThat(response.getFirst().getGroupId()).isEqualTo(guid1.toString());
		assertThat(response.getLast().getGroupId()).isEqualTo(guid2.toString());

		verify(activeDirectoryClientMock).getGroupsForUser(MUNICIPALITY_ID, DOMAIN, AD_ID);
		verify(accessGroupRepositoryMock).findByMunicipalityIdAndNamespaceAndGroupId(MUNICIPALITY_ID, NAMESPACE, guid1.toString());
		verify(accessGroupRepositoryMock).findByMunicipalityIdAndNamespaceAndGroupId(MUNICIPALITY_ID, NAMESPACE, guid2.toString());
		verify(accessUserRepositoryMock).findAllByMunicipalityIdAndNamespaceAndUserId(MUNICIPALITY_ID, NAMESPACE, AD_ID);
	}

	@Test
	void getAccessDetailsWithoutTypeFilter() {
		// Arrange
		final var guid = UUID.randomUUID();
		final var ouChild = new OUChildren().guid(guid);

		final var entity = AccessGroupEntity.create()
			.withGroupId(guid.toString())
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE)
			.withAccessByType(List.of(AccessTypeEntity
				.create()
				.withType(TYPE)
				.withAccess(List.of(AccessEntity
					.create()
					.withPattern("pattern")
					.withAccessLevel(AccessLevel.LR.name())))));

		when(activeDirectoryClientMock.getGroupsForUser(MUNICIPALITY_ID, DOMAIN, AD_ID))
			.thenReturn(List.of(ouChild));
		when(accessGroupRepositoryMock.findByMunicipalityIdAndNamespaceAndGroupId(MUNICIPALITY_ID, NAMESPACE, guid.toString()))
			.thenReturn(entity);

		// Act
		final var response = service.getAccessDetails(MUNICIPALITY_ID, NAMESPACE, AD_ID, null);

		// Assert
		assertThat(response).isNotNull().hasSize(1);
		assertThat(response.getFirst().getGroupId()).isEqualTo(guid.toString());

		verify(activeDirectoryClientMock).getGroupsForUser(MUNICIPALITY_ID, DOMAIN, AD_ID);
		verify(accessGroupRepositoryMock).findByMunicipalityIdAndNamespaceAndGroupId(MUNICIPALITY_ID, NAMESPACE, guid.toString());
		verify(accessUserRepositoryMock).findAllByMunicipalityIdAndNamespaceAndUserId(MUNICIPALITY_ID, NAMESPACE, AD_ID);
	}

	@Test
	void getAccessDetailsFilteredByType() {
		// Arrange
		final var guid1 = UUID.randomUUID();
		final var guid2 = UUID.randomUUID();
		final var ouChild1 = new OUChildren().guid(guid1);
		final var ouChild2 = new OUChildren().guid(guid2);

		final var entity1 = AccessGroupEntity.create()
			.withGroupId(guid1.toString())
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE)
			.withAccessByType(List.of(AccessTypeEntity
				.create()
				.withType(TYPE)
				.withAccess(List.of(AccessEntity
					.create()
					.withPattern("pattern1")
					.withAccessLevel(AccessLevel.LR.name())))));

		final var entity2 = AccessGroupEntity.create()
			.withGroupId(guid2.toString())
			.withMunicipalityId(MUNICIPALITY_ID)
			.withNamespace(NAMESPACE)
			.withAccessByType(List.of(AccessTypeEntity
				.create()
				.withType("otherType")
				.withAccess(List.of(AccessEntity
					.create()
					.withPattern("pattern2")
					.withAccessLevel(AccessLevel.RW.name())))));

		when(activeDirectoryClientMock.getGroupsForUser(MUNICIPALITY_ID, DOMAIN, AD_ID))
			.thenReturn(List.of(ouChild1, ouChild2));
		when(accessGroupRepositoryMock.findByMunicipalityIdAndNamespaceAndGroupId(MUNICIPALITY_ID, NAMESPACE, guid1.toString()))
			.thenReturn(entity1);
		when(accessGroupRepositoryMock.findByMunicipalityIdAndNamespaceAndGroupId(MUNICIPALITY_ID, NAMESPACE, guid2.toString()))
			.thenReturn(entity2);

		// Act
		final var response = service.getAccessDetails(MUNICIPALITY_ID, NAMESPACE, AD_ID, TYPE);

		// Assert
		assertThat(response).isNotNull().hasSize(1);
		assertThat(response.getFirst().getGroupId()).isEqualTo(guid1.toString());

		verify(activeDirectoryClientMock).getGroupsForUser(MUNICIPALITY_ID, DOMAIN, AD_ID);
		verify(accessGroupRepositoryMock).findByMunicipalityIdAndNamespaceAndGroupId(MUNICIPALITY_ID, NAMESPACE, guid1.toString());
		verify(accessGroupRepositoryMock).findByMunicipalityIdAndNamespaceAndGroupId(MUNICIPALITY_ID, NAMESPACE, guid2.toString());
		verify(accessUserRepositoryMock).findAllByMunicipalityIdAndNamespaceAndUserId(MUNICIPALITY_ID, NAMESPACE, AD_ID);
	}

	@Test
	void getAccessDetailsNoGroups() {
		// Arrange
		when(activeDirectoryClientMock.getGroupsForUser(MUNICIPALITY_ID, DOMAIN, AD_ID))
			.thenReturn(List.of());

		// Act
		final var response = service.getAccessDetails(MUNICIPALITY_ID, NAMESPACE, AD_ID, TYPE);

		// Assert
		assertThat(response).isNotNull().isEmpty();

		verify(activeDirectoryClientMock).getGroupsForUser(MUNICIPALITY_ID, DOMAIN, AD_ID);
		verify(accessUserRepositoryMock).findAllByMunicipalityIdAndNamespaceAndUserId(MUNICIPALITY_ID, NAMESPACE, AD_ID);
	}

	@Test
	void getAccessDetailsWhenAdUserNotFound() {
		// Arrange
		when(activeDirectoryClientMock.getGroupsForUser(MUNICIPALITY_ID, DOMAIN, AD_ID))
			.thenThrow(new ClientProblem(NOT_FOUND, "Not Found"));

		// Act
		final var response = service.getAccessDetails(MUNICIPALITY_ID, NAMESPACE, AD_ID, TYPE);

		// Assert
		assertThat(response).isNotNull().isEmpty();

		verify(activeDirectoryClientMock).getGroupsForUser(MUNICIPALITY_ID, DOMAIN, AD_ID);
		verifyNoInteractions(accessGroupRepositoryMock);
		verify(accessUserRepositoryMock).findAllByMunicipalityIdAndNamespaceAndUserId(MUNICIPALITY_ID, NAMESPACE, AD_ID);
	}

	@Test
	void getAccessDetailsWhenAdThrowsNonNotFound() {
		// Arrange
		final var problem = new ServerProblem(INTERNAL_SERVER_ERROR, "Something went wrong");
		when(activeDirectoryClientMock.getGroupsForUser(MUNICIPALITY_ID, DOMAIN, AD_ID))
			.thenThrow(problem);

		// Act & Assert
		assertThatThrownBy(() -> service.getAccessDetails(MUNICIPALITY_ID, NAMESPACE, AD_ID, TYPE))
			.isSameAs(problem);

		verify(activeDirectoryClientMock).getGroupsForUser(MUNICIPALITY_ID, DOMAIN, AD_ID);
		verifyNoInteractions(accessGroupRepositoryMock, accessUserRepositoryMock);
	}

	@Test
	void getResourceAccessForAdAccount() {
		// Arrange
		final var guidWithRights = UUID.randomUUID();
		final var guidWithoutRights = UUID.randomUUID();

		final var groupEntity = AccessGroupEntity.create()
			.withGroupId(guidWithRights.toString())
			.withAccessByType(List.of(
				AccessTypeEntity.create().withType("resource").withAccess(List.of(AccessEntity.create().withPattern("NS/user/**").withAccessLevel("RW"))),
				AccessTypeEntity.create().withType("label").withAccess(List.of(AccessEntity.create().withPattern("FA/**").withAccessLevel("RW")))));
		final var userEntity = AccessUserEntity.create()
			.withUserId(AD_ID)
			.withAccessByType(List.of(AccessTypeEntity.create().withType("resource").withAccess(List.of(
				AccessEntity.create().withPattern("NS/group/**").withAccessLevel("R"),
				AccessEntity.create().withAccessLevel("RW"),
				AccessEntity.create().withPattern("**")))));

		when(activeDirectoryClientMock.getGroupsForUser(MUNICIPALITY_ID, DOMAIN, AD_ID))
			.thenReturn(List.of(new OUChildren().guid(guidWithRights), new OUChildren().guid(guidWithoutRights), new OUChildren()));
		when(accessGroupRepositoryMock.findByMunicipalityIdAndNamespaceAndGroupId(MUNICIPALITY_ID, NAMESPACE, guidWithRights.toString())).thenReturn(groupEntity);
		when(accessGroupRepositoryMock.findByMunicipalityIdAndNamespaceAndGroupId(MUNICIPALITY_ID, NAMESPACE, guidWithoutRights.toString())).thenReturn(null);
		when(accessUserRepositoryMock.findAllByMunicipalityIdAndNamespaceAndUserId(MUNICIPALITY_ID, NAMESPACE, AD_ID)).thenReturn(List.of(userEntity));

		// Act
		final var result = service.getResourceAccess(MUNICIPALITY_ID, NAMESPACE, Principal.adAccount(AD_ID));

		// Assert
		assertThat(result.adGroupIds()).containsExactlyInAnyOrder(guidWithRights.toString(), guidWithoutRights.toString());
		assertThat(result.grants()).containsExactlyInAnyOrder(
			Access.create().withPattern("NS/user/**").withAccessLevel(AccessLevel.RW),
			Access.create().withPattern("NS/group/**").withAccessLevel(AccessLevel.R));

		verify(activeDirectoryClientMock).getGroupsForUser(MUNICIPALITY_ID, DOMAIN, AD_ID);
		verify(accessGroupRepositoryMock).findByMunicipalityIdAndNamespaceAndGroupId(MUNICIPALITY_ID, NAMESPACE, guidWithRights.toString());
		verify(accessGroupRepositoryMock).findByMunicipalityIdAndNamespaceAndGroupId(MUNICIPALITY_ID, NAMESPACE, guidWithoutRights.toString());
		verify(accessUserRepositoryMock).findAllByMunicipalityIdAndNamespaceAndUserId(MUNICIPALITY_ID, NAMESPACE, AD_ID);
	}

	@Test
	void getResourceAccessForAdAccountNotInAd() {
		// Arrange
		when(activeDirectoryClientMock.getGroupsForUser(MUNICIPALITY_ID, DOMAIN, AD_ID)).thenThrow(new ClientProblem(NOT_FOUND, "not found"));

		// Act
		final var result = service.getResourceAccess(MUNICIPALITY_ID, NAMESPACE, Principal.adAccount(AD_ID));

		// Assert
		assertThat(result.adGroupIds()).isEmpty();
		assertThat(result.grants()).isEmpty();

		verify(activeDirectoryClientMock).getGroupsForUser(MUNICIPALITY_ID, DOMAIN, AD_ID);
		verify(accessUserRepositoryMock).findAllByMunicipalityIdAndNamespaceAndUserId(MUNICIPALITY_ID, NAMESPACE, AD_ID);
	}

	@Test
	void getResourceAccessForClient() {
		// Arrange
		final var userEntity = AccessUserEntity.create()
			.withUserId("client:access-loader")
			.withAccessByType(List.of(
				AccessTypeEntity.create().withType("resource").withAccess(List.of(AccessEntity.create().withPattern("NS/user/**").withAccessLevel("RW"))),
				AccessTypeEntity.create().withType("delegate").withAccess(List.of(AccessEntity.create().withPattern("OTHER/**").withAccessLevel("R"), AccessEntity.create().withAccessLevel("RW")))));

		when(accessUserRepositoryMock.findAllByMunicipalityIdAndNamespaceAndUserId(MUNICIPALITY_ID, NAMESPACE, "client:access-loader")).thenReturn(List.of(userEntity));

		// Act
		final var result = service.getResourceAccess(MUNICIPALITY_ID, NAMESPACE, Principal.client("access-loader"));

		// Assert
		assertThat(result.adGroupIds()).isEmpty();
		assertThat(result.grants()).containsExactly(Access.create().withPattern("NS/user/**").withAccessLevel(AccessLevel.RW));
		assertThat(result.delegations()).containsExactly(Access.create().withPattern("OTHER/**").withAccessLevel(AccessLevel.R));

		verify(accessUserRepositoryMock).findAllByMunicipalityIdAndNamespaceAndUserId(MUNICIPALITY_ID, NAMESPACE, "client:access-loader");
		verifyNoInteractions(activeDirectoryClientMock, accessGroupRepositoryMock);
	}

	@Test
	void getResourceAccessForClientWithIncompleteDelegateEntry() {
		// Arrange
		final var userEntity = AccessUserEntity.create()
			.withUserId("client:access-loader")
			.withAccessByType(List.of(AccessTypeEntity.create().withType("delegate").withAccess(List.of(AccessEntity.create().withAccessLevel("RW")))));

		when(accessUserRepositoryMock.findAllByMunicipalityIdAndNamespaceAndUserId(MUNICIPALITY_ID, NAMESPACE, "client:access-loader")).thenReturn(List.of(userEntity));

		// Act
		final var result = service.getResourceAccess(MUNICIPALITY_ID, NAMESPACE, Principal.client("access-loader"));

		// Assert
		assertThat(result.delegations()).isEmpty();
		assertThat(result.isDelegate()).isTrue();

		verify(accessUserRepositoryMock).findAllByMunicipalityIdAndNamespaceAndUserId(MUNICIPALITY_ID, NAMESPACE, "client:access-loader");
	}

	@AfterEach
	void verifyNoMoreInteractionsOnMocks() {
		verifyNoMoreInteractions(activeDirectoryClientMock, accessGroupRepositoryMock, accessUserRepositoryMock);
	}
}
