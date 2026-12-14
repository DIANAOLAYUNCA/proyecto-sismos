package pe.edu.cssp.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.springframework.stereotype.Component;
import pe.edu.cssp.entity.Usuario;
import pe.edu.cssp.repository.UsuarioRepository;
import pe.edu.cssp.web.form.UsuarioForm;

@Component
public class UsuarioValidoValidator implements ConstraintValidator<UsuarioValido, UsuarioForm> {
    public static final int MINIMO_PASSWORD = 8;
    /** BCrypt solo usa los primeros 72 bytes. */
    private static final int MAXIMO_PASSWORD_BYTES = 72;

    private final UsuarioRepository usuarioRepository;

    public UsuarioValidoValidator(UsuarioRepository usuarioRepository) { this.usuarioRepository = usuarioRepository; }

    @Override public boolean isValid(UsuarioForm form, ConstraintValidatorContext context) {
        if (form == null) return true;
        context.disableDefaultConstraintViolation();
        boolean valido = true;

        if (form.getUsuario() != null && !form.getUsuario().isBlank()
                && esDeOtro(usuarioRepository.findByUsuarioIgnoreCase(form.getUsuario().trim()), form)) {
            valido = error(context, "usuario", "Ese nombre de usuario ya está registrado.");
        }
        if (form.getEmail() != null && !form.getEmail().isBlank()
                && esDeOtro(usuarioRepository.findByEmailIgnoreCase(form.getEmail().trim()), form)) {
            valido = error(context, "email", "Ese correo ya está registrado.");
        }

        String password = form.getPassword() == null ? "" : form.getPassword();
        if (password.isEmpty()) {
            if (form.getId() == null) valido = error(context, "password", "La contraseña es obligatoria.");
        } else if (password.length() < MINIMO_PASSWORD) {
            valido = error(context, "password", "La contraseña debe tener al menos " + MINIMO_PASSWORD + " caracteres.");
        } else if (password.getBytes(StandardCharsets.UTF_8).length > MAXIMO_PASSWORD_BYTES) {
            valido = error(context, "password", "La contraseña es demasiado larga.");
        } else if (!password.equals(form.getConfirmacion())) {
            valido = error(context, "confirmacion", "Las contraseñas no coinciden.");
        }
        return valido;
    }

    private boolean esDeOtro(Optional<Usuario> existente, UsuarioForm form) {
        return existente.map(u -> form.getId() == null || u.getId() != form.getId()).orElse(false);
    }

    private boolean error(ConstraintValidatorContext context, String campo, String mensaje) {
        context.buildConstraintViolationWithTemplate(mensaje).addPropertyNode(campo).addConstraintViolation();
        return false;
    }
}
