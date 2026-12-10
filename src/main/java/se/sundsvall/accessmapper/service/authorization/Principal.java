package se.sundsvall.accessmapper.service.authorization;

/**
 * The identified caller. An AD user is stored with its AD account as user id, exactly as today, so that its rights
 * survive a switch from {@code X-Sent-By} to a verified identity. A WSO2 user is stored with the prefix {@code wso2:},
 * which an AD account can never contain, so that the two can never be mistaken for each other.
 *
 * @param type the kind of caller
 * @param id   the AD account or the WSO2 user name
 */
public record Principal(Type type, String id) {

	public static final String WSO2_PREFIX = "wso2:";

	public enum Type {
		AD_ACCOUNT,
		WSO2
	}

	public static Principal adAccount(final String id) {
		return new Principal(Type.AD_ACCOUNT, id);
	}

	public static Principal wso2(final String id) {
		return new Principal(Type.WSO2, id);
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
			case WSO2 -> WSO2_PREFIX + id;
		};
	}
}
