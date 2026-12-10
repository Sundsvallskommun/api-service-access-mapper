package se.sundsvall.accessmapper.service;

import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import se.sundsvall.accessmapper.api.model.AccessUser;
import se.sundsvall.accessmapper.integration.db.AccessUserRepository;
import se.sundsvall.accessmapper.integration.db.model.AccessUserEntity;
import se.sundsvall.accessmapper.service.authorization.AuthorizationService;
import se.sundsvall.dept44.problem.Problem;

import static org.springframework.http.HttpStatus.NOT_FOUND;
import static se.sundsvall.accessmapper.api.model.AccessLevel.R;
import static se.sundsvall.accessmapper.api.model.AccessLevel.RW;
import static se.sundsvall.accessmapper.service.authorization.ResourceKind.USER;
import static se.sundsvall.accessmapper.service.mapper.Mapper.toAccessUser;
import static se.sundsvall.accessmapper.service.mapper.Mapper.toAccessUserEntity;
import static se.sundsvall.accessmapper.service.mapper.Mapper.toAccessUsers;
import static se.sundsvall.accessmapper.service.mapper.Mapper.updateAccessUserEntity;
import static se.sundsvall.accessmapper.service.util.SpecificationBuilder.withOrigin;
import static se.sundsvall.accessmapper.service.util.SpecificationBuilder.withPattern;
import static se.sundsvall.accessmapper.service.util.SpecificationBuilder.withUserMunicipalityId;
import static se.sundsvall.accessmapper.service.util.SpecificationBuilder.withUserNamespace;
import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;

@Service
public class AccessUserService {

	private final AccessUserRepository accessUserRepository;
	private final AuthorizationService authorizationService;

	public AccessUserService(final AccessUserRepository accessUserRepository, final AuthorizationService authorizationService) {
		this.accessUserRepository = accessUserRepository;
		this.authorizationService = authorizationService;
	}

	public List<AccessUser> getAccessUsers(final String municipalityId, final String namespace, final String origin, final String pattern) {
		final var specification = withUserMunicipalityId(municipalityId)
			.and(withUserNamespace(namespace))
			.and(withOrigin(origin))
			.and(withPattern(pattern));

		return authorizationService.filterReadable(municipalityId, namespace, USER, toAccessUsers(accessUserRepository.findAll(specification)), AccessUser::getUserId);
	}

	public AccessUser getAccessUser(final String municipalityId, final String namespace, final String id) {
		authorizationService.verifyNamespaceAccess(municipalityId, namespace, USER, R);
		final var entity = getAccessUserEntity(municipalityId, namespace, id);
		authorizationService.verifyUserAccess(municipalityId, namespace, entity.getUserId(), R);

		return toAccessUser(entity);
	}

	public AccessUser createAccessUser(final String municipalityId, final String namespace, final AccessUser accessUser) {
		authorizationService.verifyUserAccess(municipalityId, namespace, accessUser.getUserId(), RW);

		final var entity = toAccessUserEntity(municipalityId, namespace, accessUser);
		final var savedEntity = accessUserRepository.save(entity);
		return toAccessUser(savedEntity);
	}

	public void updateAccessUser(final String municipalityId, final String namespace, final String id, final AccessUser accessUser) {
		authorizationService.verifyNamespaceAccess(municipalityId, namespace, USER, RW);
		final var existingEntity = getAccessUserEntity(municipalityId, namespace, id);
		authorizationService.verifyUserAccess(municipalityId, namespace, existingEntity.getUserId(), RW);
		if (!Objects.equals(existingEntity.getUserId(), accessUser.getUserId())) {
			authorizationService.verifyUserAccess(municipalityId, namespace, accessUser.getUserId(), RW);
		}

		updateAccessUserEntity(existingEntity, accessUser);
		accessUserRepository.save(existingEntity);
	}

	public void deleteAccessUser(final String municipalityId, final String namespace, final String id) {
		authorizationService.verifyNamespaceAccess(municipalityId, namespace, USER, RW);
		final var entity = getAccessUserEntity(municipalityId, namespace, id);
		authorizationService.verifyUserAccess(municipalityId, namespace, entity.getUserId(), RW);

		accessUserRepository.delete(entity);
	}

	private AccessUserEntity getAccessUserEntity(final String municipalityId, final String namespace, final String id) {
		return accessUserRepository.findByMunicipalityIdAndNamespaceAndId(municipalityId, namespace, id)
			.orElseThrow(() -> Problem.valueOf(NOT_FOUND,
				"Access user not found for municipalityId: %s, namespace: %s, id: %s.".formatted(
					sanitizeForLogging(municipalityId),
					sanitizeForLogging(namespace),
					sanitizeForLogging(id))));
	}
}
