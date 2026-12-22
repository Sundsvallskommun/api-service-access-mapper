package se.sundsvall.accessmapper.service;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import se.sundsvall.accessmapper.api.model.AccessGroup;
import se.sundsvall.accessmapper.integration.db.AccessGroupRepository;
import se.sundsvall.accessmapper.integration.db.model.AccessGroupEntity;
import se.sundsvall.accessmapper.service.authorization.AuthorizationService;
import se.sundsvall.dept44.problem.Problem;

import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static se.sundsvall.accessmapper.api.model.AccessLevel.R;
import static se.sundsvall.accessmapper.api.model.AccessLevel.RW;
import static se.sundsvall.accessmapper.service.authorization.ResourceKind.GROUP;
import static se.sundsvall.accessmapper.service.mapper.Mapper.toAccessGroup;
import static se.sundsvall.accessmapper.service.mapper.Mapper.toAccessGroupEntity;
import static se.sundsvall.accessmapper.service.mapper.Mapper.toAccessGroups;
import static se.sundsvall.accessmapper.service.util.SpecificationBuilder.withAccessType;
import static se.sundsvall.accessmapper.service.util.SpecificationBuilder.withMunicipalityId;
import static se.sundsvall.accessmapper.service.util.SpecificationBuilder.withNamespace;
import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;

@Service
public class AccessGroupService {

	private final AccessGroupRepository accessGroupRepository;
	private final AuthorizationService authorizationService;

	public AccessGroupService(final AccessGroupRepository accessGroupRepository, final AuthorizationService authorizationService) {
		this.accessGroupRepository = accessGroupRepository;
		this.authorizationService = authorizationService;
	}

	public AccessGroup getAccessGroup(final String municipalityId, final String namespace, final String id) {
		authorizationService.verifyNamespaceAccess(municipalityId, namespace, GROUP, R);
		final var entity = getAccessGroupEntity(municipalityId, namespace, id);
		authorizationService.verifyGroupAccess(municipalityId, namespace, entity.getGroupId(), R);

		return toAccessGroup(entity);
	}

	public List<AccessGroup> getAccessGroups(final String municipalityId, final String namespace, final String type) {
		final var specification = withMunicipalityId(municipalityId)
			.and(withNamespace(namespace))
			.and(withAccessType(type));

		return authorizationService.filterReadable(municipalityId, namespace, GROUP, toAccessGroups(accessGroupRepository.findAll(specification)), AccessGroup::getGroupId);
	}

	public void createAccessGroup(final String municipalityId, final String namespace, final AccessGroup accessGroup) {
		authorizationService.verifyGroupAccess(municipalityId, namespace, accessGroup.getGroupId(), RW);

		if (accessGroupRepository.existsByMunicipalityIdAndNamespaceAndGroupId(municipalityId, namespace, accessGroup.getGroupId())) {
			throw Problem.valueOf(CONFLICT,
				"Access group already exists for municipalityId: %s, namespace: %s, groupId: %s.".formatted(
					sanitizeForLogging(municipalityId),
					sanitizeForLogging(namespace),
					sanitizeForLogging(accessGroup.getGroupId())));
		}
		final var entity = toAccessGroupEntity(municipalityId, namespace, accessGroup);
		accessGroupRepository.save(entity);
	}

	public void updateAccessGroup(final String municipalityId, final String namespace, final String id, final AccessGroup accessGroup) {
		authorizationService.verifyNamespaceAccess(municipalityId, namespace, GROUP, RW);
		final var existingEntity = getAccessGroupEntity(municipalityId, namespace, id);
		authorizationService.verifyGroupAccess(municipalityId, namespace, existingEntity.getGroupId(), RW);
		if (!Objects.equals(existingEntity.getGroupId(), accessGroup.getGroupId())) {
			authorizationService.verifyGroupAccess(municipalityId, namespace, accessGroup.getGroupId(), RW);
		}

		final var newEntity = toAccessGroupEntity(municipalityId, namespace, accessGroup);
		newEntity.setId(existingEntity.getId());

		accessGroupRepository.save(newEntity);
	}

	public void deleteAccessGroup(final String municipalityId, final String namespace, final String id) {
		authorizationService.verifyNamespaceAccess(municipalityId, namespace, GROUP, RW);
		final var entity = getAccessGroupEntity(municipalityId, namespace, id);
		authorizationService.verifyGroupAccess(municipalityId, namespace, entity.getGroupId(), RW);

		accessGroupRepository.delete(entity);
	}

	public AccessGroupEntity getAccessGroupEntity(final String municipalityId, final String namespace, final String id) {
		return Optional.ofNullable(accessGroupRepository.findByMunicipalityIdAndNamespaceAndId(municipalityId, namespace, id))
			.orElseThrow(() -> Problem.valueOf(NOT_FOUND,
				"Access group not found for municipalityId: %s, namespace: %s, id: %s.".formatted(
					sanitizeForLogging(municipalityId),
					sanitizeForLogging(namespace),
					sanitizeForLogging(id))));
	}

}
