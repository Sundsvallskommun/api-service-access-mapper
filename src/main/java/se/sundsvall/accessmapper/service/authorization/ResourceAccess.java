package se.sundsvall.accessmapper.service.authorization;

import java.util.List;
import java.util.Set;
import se.sundsvall.accessmapper.api.model.Access;

/**
 * A caller's rights in access-mapper's own namespace.
 *
 * @param grants     the caller's access of type {@code resource}, from its AD groups and its own user entries
 * @param adGroupIds the GUIDs of all AD groups the caller is a member of, whether they hold rights or not
 */
public record ResourceAccess(List<Access> grants, Set<String> adGroupIds) {

	public static final ResourceAccess NONE = new ResourceAccess(List.of(), Set.of());

	public ResourceAccess {
		grants = List.copyOf(grants);
		adGroupIds = Set.copyOf(adGroupIds);
	}
}
