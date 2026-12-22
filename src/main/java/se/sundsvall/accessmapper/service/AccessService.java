package se.sundsvall.accessmapper.service;

import generated.se.sundsvall.activedirectory.OUChildren;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import se.sundsvall.accessmapper.api.model.Access;
import se.sundsvall.accessmapper.api.model.AccessGroup;
import se.sundsvall.accessmapper.integration.activedirectory.ActiveDirectoryClient;
import se.sundsvall.accessmapper.integration.activedirectory.configuration.ActiveDirectoryProperties;
import se.sundsvall.accessmapper.integration.db.AccessGroupRepository;
import se.sundsvall.accessmapper.integration.db.AccessUserRepository;
import se.sundsvall.accessmapper.integration.db.model.AccessTypeEntity;
import se.sundsvall.accessmapper.service.authorization.Principal;
import se.sundsvall.accessmapper.service.authorization.ResourceAccess;
import se.sundsvall.accessmapper.service.mapper.Mapper;
import se.sundsvall.dept44.problem.ThrowableProblem;

import static java.util.Objects.nonNull;
import static java.util.stream.Collectors.toSet;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static se.sundsvall.accessmapper.service.mapper.Mapper.toAccessGroups;

@Service
public class AccessService {

	private static final String RESOURCE_TYPE = "resource";
	private static final String DELEGATE_TYPE = "delegate";

	private final ActiveDirectoryClient activeDirectoryClient;
	private final ActiveDirectoryProperties activeDirectoryProperties;
	private final AccessGroupRepository accessGroupRepository;
	private final AccessUserRepository accessUserRepository;

	public AccessService(final ActiveDirectoryClient activeDirectoryClient, final ActiveDirectoryProperties activeDirectoryProperties, final AccessGroupRepository accessGroupRepository, final AccessUserRepository accessUserRepository) {
		this.activeDirectoryClient = activeDirectoryClient;
		this.activeDirectoryProperties = activeDirectoryProperties;
		this.accessGroupRepository = accessGroupRepository;
		this.accessUserRepository = accessUserRepository;
	}

	public List<AccessGroup> getAccessDetails(final String municipalityId, final String namespace, final String adId, final String type) {

		final var accessGroups = getAdGroups(municipalityId, adId).stream()
			.map(OUChildren::getGuid)
			.filter(Objects::nonNull)
			.map(guid -> accessGroupRepository.findByMunicipalityIdAndNamespaceAndGroupId(municipalityId, namespace, guid.toString()))
			.filter(Objects::nonNull)
			.map(accessGroup -> {
				accessGroup.setAccessByType(filterAccessByType(accessGroup.getAccessByType(), type));
				return accessGroup;
			})
			.filter(accessGroup -> !accessGroup.getAccessByType().isEmpty())
			.toList();

		final var result = new ArrayList<>(toAccessGroups(accessGroups));

		accessUserRepository.findAllByMunicipalityIdAndNamespaceAndUserId(municipalityId, namespace, adId)
			.stream()
			.map(user -> {
				user.setAccessByType(filterAccessByType(user.getAccessByType(), type));
				return user;
			})
			.filter(user -> !user.getAccessByType().isEmpty())
			.map(Mapper::toAccessGroupFromUser)
			.forEach(result::add);

		return result;
	}

	/**
	 * Looks up the rights of a client or a user in the given namespace, from its AD groups and its own user entries: its
	 * access of type {@code resource} and {@code delegate}, plus the AD groups it is a member of. A calling system has no
	 * AD
	 * groups and is only looked up as a user.
	 *
	 * @param  municipalityId the municipality
	 * @param  namespace      access-mapper's own namespace
	 * @param  principal      the client or the user
	 * @return                its rights
	 */
	public ResourceAccess getResourceAccess(final String municipalityId, final String namespace, final Principal principal) {
		final var adGroupIds = Optional.of(principal)
			.filter(Principal::isAdAccount)
			.map(adAccount -> getAdGroups(municipalityId, adAccount.id()).stream()
				.map(OUChildren::getGuid)
				.filter(Objects::nonNull)
				.map(UUID::toString)
				.collect(toSet()))
			.orElse(Set.of());

		final var groupAccess = adGroupIds.stream()
			.map(guid -> accessGroupRepository.findByMunicipalityIdAndNamespaceAndGroupId(municipalityId, namespace, guid))
			.filter(Objects::nonNull)
			.flatMap(accessGroup -> Optional.ofNullable(accessGroup.getAccessByType()).orElse(List.of()).stream());

		final var userAccess = accessUserRepository.findAllByMunicipalityIdAndNamespaceAndUserId(municipalityId, namespace, principal.userId()).stream()
			.flatMap(user -> Optional.ofNullable(user.getAccessByType()).orElse(List.of()).stream());

		final var accessTypes = Stream.concat(groupAccess, userAccess).toList();

		final var isDelegate = accessTypes.stream().anyMatch(accessType -> DELEGATE_TYPE.equals(accessType.getType()));

		return new ResourceAccess(toAccessOfType(accessTypes, RESOURCE_TYPE), toAccessOfType(accessTypes, DELEGATE_TYPE), isDelegate, adGroupIds);
	}

	private static List<Access> toAccessOfType(final List<AccessTypeEntity> accessTypes, final String type) {
		return accessTypes.stream()
			.filter(accessType -> type.equals(accessType.getType()))
			.flatMap(accessType -> Optional.ofNullable(accessType.getAccess()).orElse(List.of()).stream())
			// An entry without pattern or level grants nothing
			.filter(access -> nonNull(access.getPattern()) && nonNull(access.getAccessLevel()))
			.map(Mapper::toAccess)
			.toList();

	}

	private List<OUChildren> getAdGroups(final String municipalityId, final String adId) {
		try {
			return activeDirectoryClient.getGroupsForUser(municipalityId, activeDirectoryProperties.domain(), adId);
		} catch (final ThrowableProblem e) {
			if (NOT_FOUND == e.getStatus()) {
				return Collections.emptyList();
			}
			throw e;
		}
	}

	private List<AccessTypeEntity> filterAccessByType(final List<AccessTypeEntity> accessByType, final String type) {
		if (type == null) {
			return accessByType;
		}
		return Optional.ofNullable(accessByType).orElse(List.of()).stream()
			.filter(accessType -> type.equals(accessType.getType()))
			.toList();
	}
}
