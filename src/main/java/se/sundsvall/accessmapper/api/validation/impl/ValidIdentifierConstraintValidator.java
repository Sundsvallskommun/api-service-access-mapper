package se.sundsvall.accessmapper.api.validation.impl;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.regex.Pattern;
import se.sundsvall.accessmapper.api.validation.ValidIdentifier;

public class ValidIdentifierConstraintValidator implements ConstraintValidator<ValidIdentifier, String> {

	// The printable ASCII characters, from ! to ~, which leaves out space
	private static final Pattern IDENTIFIER_PATTERN = Pattern.compile("[!-~]+");

	@Override
	public boolean isValid(final String value, final ConstraintValidatorContext context) {
		if (value == null) {
			return true; // Let @NotNull handle null separately
		}
		return IDENTIFIER_PATTERN.matcher(value).matches();
	}
}
