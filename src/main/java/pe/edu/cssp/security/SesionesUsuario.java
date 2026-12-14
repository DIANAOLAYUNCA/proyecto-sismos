package pe.edu.cssp.security;

import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

/**
 * Cierra las sesiones abiertas de una cuenta cuando se desactiva o cambia su rol o contraseña,
 * para que el cambio se aplique de inmediato y no recién en el siguiente inicio de sesión.
 */
@Component
public class SesionesUsuario {
    private final SessionRegistry registro;

    public SesionesUsuario(SessionRegistry registro) {
        this.registro = registro;
    }

    public void cerrar(String username) {
        registro.getAllPrincipals().stream()
                .filter(p -> p instanceof UserDetails u && u.getUsername().equalsIgnoreCase(username))
                .flatMap(p -> registro.getAllSessions(p, false).stream())
                .forEach(SessionInformation::expireNow);
    }
}
