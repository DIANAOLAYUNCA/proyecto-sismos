package pe.edu.cssp.security;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import pe.edu.cssp.entity.RolModuloPermiso;
import pe.edu.cssp.entity.Usuario;
import pe.edu.cssp.repository.RolModuloPermisoRepository;
import pe.edu.cssp.repository.UsuarioRepository;

/**
 * Carga el usuario que inicia sesión (solo cuentas ACTIVO) con sus permisos:
 * {@code ROLE_<codigo del rol>} más una autoridad {@code MODULO_ACCION} por cada permiso
 * que su rol tiene en la tabla Rol_Modulo_Permiso (por ejemplo {@code EVENTO_CREAR}).
 */
@Service
public class UsuarioDetailsService implements UserDetailsService {
    private final UsuarioRepository usuarioRepository;
    private final RolModuloPermisoRepository permisoRepository;

    public UsuarioDetailsService(UsuarioRepository usuarioRepository, RolModuloPermisoRepository permisoRepository) {
        this.usuarioRepository = usuarioRepository;
        this.permisoRepository = permisoRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Usuario usuario = usuarioRepository.findByUsuarioAndEstado(username, "ACTIVO")
                .orElseThrow(() -> new UsernameNotFoundException("Usuario o contraseña incorrectos."));

        return User.withUsername(usuario.getUsuario())
                .password(usuario.getPasswordHash())
                .authorities(autoridades(usuario))
                .build();
    }

    private List<GrantedAuthority> autoridades(Usuario usuario) {
        List<GrantedAuthority> autoridades = new ArrayList<>();
        autoridades.add(new SimpleGrantedAuthority("ROLE_" + usuario.getRol().getCodigo()));
        for (RolModuloPermiso permiso : permisoRepository.findByRol_Id(usuario.getRol().getId())) {
            String modulo = permiso.getModulo().getCodigo().toUpperCase(Locale.ROOT);
            if (permiso.isPuedeLeer()) autoridades.add(new SimpleGrantedAuthority(modulo + "_LEER"));
            if (permiso.isPuedeCrear()) autoridades.add(new SimpleGrantedAuthority(modulo + "_CREAR"));
            if (permiso.isPuedeActualizar()) autoridades.add(new SimpleGrantedAuthority(modulo + "_ACTUALIZAR"));
            if (permiso.isPuedeEliminar()) autoridades.add(new SimpleGrantedAuthority(modulo + "_ELIMINAR"));
        }
        return autoridades;
    }
}
