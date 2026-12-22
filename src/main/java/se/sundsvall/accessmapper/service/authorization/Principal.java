package se.sundsvall.accessmapper.service.authorization;

/**
 * The identified caller. An AD user is stored with its AD account as user id, exactly as today, so that its rights
 * survive a switch from {@code X-Sent-By} to a verified identity. A calling system is stored with the prefix
 * {@code client:},
 * which an AD account can never contain, so that the two can never be mistaken for each other.
 *
 * @param type the kind of caller
 * @param id   the AD account or the id of the calling system
 */
public record Principal(Type type, String id) {

	public static final String CLIENT_PREFIX = "client:";

	public enum Type {
		AD_ACCOUNT,
		CLIENT
	}

	public static Principal adAccount(final String id) {
		return new Principal(Type.AD_ACCOUNT, id);
	}

	public static Principal client(final String id) {
		return new Principal(Type.CLIENT, id);
	}

	public boolean isAdAccount() {
		return type == Type.AD_ACCOUNT;
	}

	/**
	 * @return the user id under which the principal's rights are stored in access-mapper
	 */
	public String userId() {
		return switch (type) {
			case AD_ACCOUNT -> id;
			case CLIENT -> CLIENT_PREFIX + id;
		};
	}
}
