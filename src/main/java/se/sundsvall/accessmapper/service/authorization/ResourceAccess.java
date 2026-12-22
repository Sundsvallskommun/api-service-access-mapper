package se.sundsvall.accessmapper.service.authorization;

import java.util.List;
import java.util.Set;
import se.sundsvall.accessmapper.api.model.Access;

/**
 * The rights of a client or a user in access-mapper's own namespace.
 *
 * @param grants      its access of type {@code resource}: what it may administer itself
 * @param delegations its access of type {@code delegate}: where it may call on behalf of a user. Only used for clients
 * @param isDelegate  whether it has an entry of type {@code delegate} at all, also one that is incomplete and gives no
 *                    right
 * @param adGroupIds  the GUIDs of all AD groups it is a member of, whether they hold rights or not
 */
public record ResourceAccess(List<Access> grants, List<Access> delegations, boolean isDelegate, Set<String> adGroupIds) {

	public static final ResourceAccess NONE = new ResourceAccess(List.of(), List.of(), false, Set.of());

	public ResourceAccess {
		grants = List.copyOf(grants);
		delegations = List.copyOf(delegations);
		adGroupIds = Set.copyOf(adGroupIds);
	}
}
