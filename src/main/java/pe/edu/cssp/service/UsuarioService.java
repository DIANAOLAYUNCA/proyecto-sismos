package pe.edu.cssp.service;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.cssp.entity.Rol;
import pe.edu.cssp.entity.RolModuloPermiso;
import pe.edu.cssp.entity.Usuario;
import pe.edu.cssp.repository.RolModuloPermisoRepository;
import pe.edu.cssp.repository.RolRepository;
import pe.edu.cssp.repository.UsuarioRepository;
import pe.edu.cssp.security.SesionesUsuario;
import pe.edu.cssp.web.error.RecursoNoEncontradoException;
import pe.edu.cssp.web.error.ReglaNegocioException;
import pe.edu.cssp.web.form.UsuarioForm;

/**
 * Registro y administración de usuarios. Las cuentas no se borran: se desactivan.
 * Siempre debe quedar al menos un administrador activo, y nadie puede quitarse su propio acceso.
 */
@Service
public class UsuarioService {
    private static final String ACTIVO = "ACTIVO";
    private static final String INACTIVO = "INACTIVO";
    private static final String ADMIN = "ADMIN";

    private final UsuarioRepository usuarioRepository;
    private final RolRepository rolRepository;
    private final RolModuloPermisoRepository permisoRepository;
    private final PasswordEncoder passwordEncoder;
    private final SesionesUsuario sesiones;

    public UsuarioService(UsuarioRepository usuarioRepository, RolRepository rolRepository,
                          RolModuloPermisoRepository permisoRepository, PasswordEncoder passwordEncoder,
                          SesionesUsuario sesiones) {
        this.usuarioRepository = usuarioRepository;
        this.rolRepository = rolRepository;
        this.permisoRepository = permisoRepository;
        this.passwordEncoder = passwordEncoder;
        this.sesiones = sesiones;
    }

    @Transactional(readOnly = true)
    public Page<Usuario> buscar(String texto, Integer rolId, String estado, Pageable pageable) {
        return usuarioRepository.buscar(texto == null ? "" : texto.trim(), rolId == null ? 0 : rolId,
                estado == null ? "" : estado.trim(), pageable);
    }

    @Transactional(readOnly = true)
    public Usuario buscarPorId(int id) {
        return usuarioRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("No existe el usuario solicitado."));
    }

    @Transactional(readOnly = true)
    public List<Rol> roles() { return rolRepository.findAllByOrderByIdAsc(); }

    @Transactional(readOnly = true)
    public List<RolModuloPermiso> permisosDe(int rolId) { return permisoRepository.findByRol_Id(rolId); }

    @Transactional
    public Usuario registrar(UsuarioForm form, String actor) {
        Usuario usuario = new Usuario();
        copiar(form, usuario, rolDe(form.getRolId()));
        usuario.setPasswordHash(passwordEncoder.encode(form.getPassword()));
        usuario.setEstado(ACTIVO);
        usuario.setCreacionFecha(LocalDateTime.now());
        usuario.setCreacionUsuario(actor);
        return usuarioRepository.save(usuario);
    }

    @Transactional
    public Usuario actualizar(int id, UsuarioForm form, String actor) {
        Usuario usuario = buscarPorId(id);
        Rol rol = rolDe(form.getRolId());
        String usuarioAnterior = usuario.getUsuario();
        boolean cambiaRol = usuario.getRol().getId() != rol.getId();
        boolean cambiaNombre = !usuarioAnterior.equals(form.getUsuario().trim());
        boolean cambiaPassword = form.getPassword() != null && !form.getPassword().isEmpty();

        if (esElMismo(usuario, actor) && cambiaRol) throw new ReglaNegocioException("No puedes cambiar tu propio rol.");
        if (esElMismo(usuario, actor) && cambiaNombre) {
            throw new ReglaNegocioException("No puedes cambiar tu propio nombre de usuario.");
        }
        if (cambiaRol && esUltimoAdministrador(usuario)) {
            throw new ReglaNegocioException("Debe quedar al menos un administrador activo.");
        }

        boolean propia = esElMismo(usuario, actor);
        copiar(form, usuario, rol);
        if (cambiaPassword) usuario.setPasswordHash(passwordEncoder.encode(form.getPassword()));
        usuario.setActualizacionFecha(LocalDateTime.now());
        usuario.setActualizacionUsuario(actor);
        Usuario guardado = usuarioRepository.save(usuario);
        if (!propia && (cambiaRol || cambiaNombre || cambiaPassword)) sesiones.cerrar(usuarioAnterior);
        return guardado;
    }

    /** Activa o desactiva la cuenta. Una cuenta inactiva no puede iniciar sesión. */
    @Transactional
    public Usuario cambiarEstado(int id, boolean activar, String actor) {
        Usuario usuario = buscarPorId(id);
        if (!activar) {
            if (esElMismo(usuario, actor)) throw new ReglaNegocioException("No puedes desactivar tu propia cuenta.");
            if (esUltimoAdministrador(usuario)) {
                throw new ReglaNegocioException("Debe quedar al menos un administrador activo.");
            }
        }
        usuario.setEstado(activar ? ACTIVO : INACTIVO);
        usuario.setActualizacionFecha(LocalDateTime.now());
        usuario.setActualizacionUsuario(actor);
        Usuario guardado = usuarioRepository.save(usuario);
        if (!activar) sesiones.cerrar(guardado.getUsuario());
        return guardado;
    }

    private Rol rolDe(Integer rolId) {
        return rolRepository.findById(rolId)
                .orElseThrow(() -> new ReglaNegocioException("El rol seleccionado no existe."));
    }

    private void copiar(UsuarioForm form, Usuario usuario, Rol rol) {
        usuario.setNombres(form.getNombres().trim());
        usuario.setApellidos(form.getApellidos().trim());
        usuario.setEmail(form.getEmail().trim());
        usuario.setUsuario(form.getUsuario().trim());
        usuario.setRol(rol);
    }

    private boolean esElMismo(Usuario usuario, String actor) {
        return usuario.getUsuario().equalsIgnoreCase(actor);
    }

    private boolean esUltimoAdministrador(Usuario usuario) {
        return ADMIN.equals(usuario.getRol().getCodigo()) && ACTIVO.equals(usuario.getEstado())
                && usuarioRepository.countByRol_CodigoAndEstado(ADMIN, ACTIVO) <= 1;
    }
}
