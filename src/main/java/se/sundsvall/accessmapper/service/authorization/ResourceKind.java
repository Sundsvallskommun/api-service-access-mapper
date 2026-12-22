package se.sundsvall.accessmapper.service.authorization;

/**
 * What an access pattern of type {@code resource} points at: {@code <namespace>/group/<groupId>} or
 * {@code <namespace>/user/<userId>}.
 */
public enum ResourceKind {
	GROUP("group", "groups"),
	USER("user", "users");

	private final String segment;
	private final String plural;

	ResourceKind(final String segment, final String plural) {
		this.segment = segment;
		this.plural = plural;
	}

	public String segment() {
		return segment;
	}

	public String plural() {
		return plural;
	}
}
