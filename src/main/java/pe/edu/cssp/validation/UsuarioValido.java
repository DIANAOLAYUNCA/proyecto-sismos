package pe.edu.cssp.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Usuario y correo sin repetir, y contraseña correcta. */
@Target(ElementType.TYPE) @Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = UsuarioValidoValidator.class)
public @interface UsuarioValido {
    String message() default "Revise los datos del usuario.";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}
