package se.sundsvall.accessmapper.service.authorization;

import java.util.Optional;

/**
 * Who a request says it comes from. Whether the client may speak for the user it names is not decided here but by its
 * rights, see {@link AuthorizationService}.
 *
 * @param client    the calling system, empty if it could not be identified
 * @param namesUser whether the request has an {@code X-Sent-By} header, valid or not
 * @param user      the AD user named in {@code X-Sent-By}, empty if there is none or if it is not a valid AD account
 */
public record Caller(Optional<Principal> client, boolean namesUser, Optional<Principal> user) {

	public static final Caller UNIDENTIFIED = new Caller(Optional.empty(), false, Optional.empty());
}
