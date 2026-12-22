package se.sundsvall.accessmapper.api.validation.impl;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class ValidIdentifierConstraintValidatorTest {

	private final ValidIdentifierConstraintValidator validator = new ValidIdentifierConstraintValidator();

	@ParameterizedTest
	@ValueSource(strings = {
		"joe01doe", "client:DOMAIN/access-loader", "client:access-loader@example.com", "550e8400-e29b-41d4-a716-446655440000", "first.last_1"
	})
	void testValidValue(final String value) {
		assertThat(validator.isValid(value, null)).isTrue();
	}

	@Test
	void testNullIsValid() {
		// Null must return true - @NotNull handles null separately
		assertThat(validator.isValid(null, null)).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"", "joe01doe ", " joe01doe", "joe 01doe", "joe\t01doe", "jöe01doe", "LOCAL STORED USER ACCESS"
	})
	void testInvalidValue(final String value) {
		assertThat(validator.isValid(value, null)).isFalse();
	}
}
