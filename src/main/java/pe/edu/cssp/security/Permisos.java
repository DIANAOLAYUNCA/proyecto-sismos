package pe.edu.cssp.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Consulta los permisos del usuario conectado. Las plantillas lo usan como {@code @permisos}
 * para mostrar solo lo que cada rol puede hacer. El administrador puede todo.
 */
@Component("permisos")
public class Permisos {
    public boolean esAdmin() {
        return tiene("ROLE_ADMIN");
    }

    public boolean puede(String modulo, String accion) {
        return esAdmin() || tiene(modulo + "_" + accion);
    }

    /** Código del rol del usuario conectado (ADMIN, ANALISTA...), o cadena vacía. */
    public String rol() {
        Authentication autenticacion = SecurityContextHolder.getContext().getAuthentication();
        if (autenticacion == null) return "";
        return autenticacion.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring("ROLE_".length()))
                .findFirst().orElse("");
    }

    private boolean tiene(String autoridad) {
        Authentication autenticacion = SecurityContextHolder.getContext().getAuthentication();
        return autenticacion != null && autenticacion.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals(autoridad));
    }
}
