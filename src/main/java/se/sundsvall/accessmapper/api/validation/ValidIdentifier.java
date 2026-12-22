package se.sundsvall.accessmapper.api.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import se.sundsvall.accessmapper.api.validation.impl.ValidIdentifierConstraintValidator;

import static java.lang.annotation.ElementType.CONSTRUCTOR;
import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.ElementType.TYPE_USE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

/**
 * A group id or user id that is written: only printable ASCII characters except space. No whitespace or letters such as
 * å, that
 * the database could take for another id. A custom annotation rather than {@code @Pattern}, so that the schema shared
 * with the lookup response, which holds ids such as {@code LOCAL STORED USER ACCESS}, gets no pattern.
 */
@Documented
@Target({
	CONSTRUCTOR, FIELD, PARAMETER, TYPE_USE
})
@Retention(RUNTIME)
@Constraint(validatedBy = ValidIdentifierConstraintValidator.class)
public @interface ValidIdentifier {

	String message() default "can only contain printable ASCII characters except space";

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};
}
