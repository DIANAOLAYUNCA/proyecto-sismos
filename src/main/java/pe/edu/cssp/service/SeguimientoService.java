package pe.edu.cssp.service;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.cssp.entity.Evento;
import pe.edu.cssp.entity.Seguimiento;
import pe.edu.cssp.entity.Usuario;
import pe.edu.cssp.repository.EventoRepository;
import pe.edu.cssp.repository.SeguimientoRepository;
import pe.edu.cssp.repository.UsuarioRepository;
import pe.edu.cssp.web.error.RecursoNoEncontradoException;
import pe.edu.cssp.web.error.ReglaNegocioException;
import pe.edu.cssp.web.form.SeguimientoForm;

/**
 * Seguimiento de los sismos. Es un historial: no se borra. El estado del seguimiento más reciente
 * pasa a ser el estado del sismo.
 */
@Service
public class SeguimientoService {
    private final SeguimientoRepository seguimientoRepository;
    private final EventoRepository eventoRepository;
    private final UsuarioRepository usuarioRepository;

    public SeguimientoService(SeguimientoRepository seguimientoRepository, EventoRepository eventoRepository,
                              UsuarioRepository usuarioRepository) {
        this.seguimientoRepository = seguimientoRepository;
        this.eventoRepository = eventoRepository;
        this.usuarioRepository = usuarioRepository;
    }

    @Transactional(readOnly = true)
    public Page<Seguimiento> buscar(String texto, String estado, Pageable pageable) {
        return seguimientoRepository.buscar(texto == null ? "" : texto.trim(), estado == null ? "" : estado.trim(), pageable);
    }

    @Transactional(readOnly = true)
    public Seguimiento buscarPorId(int id) {
        return seguimientoRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("No existe el seguimiento solicitado."));
    }

    @Transactional(readOnly = true)
    public List<Seguimiento> delEvento(int eventoId) {
        return seguimientoRepository.findByEvento_IdOrderByIdDesc(eventoId);
    }

    /** Sismos que todavía admiten seguimiento, del más reciente al más antiguo. */
    @Transactional(readOnly = true)
    public List<Evento> eventosAbiertos() {
        return eventoRepository.findAll(Sort.by(Sort.Direction.DESC, "fechaHora")).stream()
                .filter(this::admiteSeguimiento)
                .toList();
    }

    /** Cuentas activas que pueden hacerse cargo: el perfil de solo consulta no. */
    @Transactional(readOnly = true)
    public List<Usuario> responsables() {
        return usuarioRepository.findAll(Sort.by("apellidos", "nombres")).stream()
                .filter(this::puedeSerResponsable)
                .toList();
    }

    @Transactional
    public Seguimiento registrar(SeguimientoForm form, String actor) {
        Evento evento = eventoRepository.findById(form.getEventoId())
                .orElseThrow(() -> new ReglaNegocioException("El sismo seleccionado no existe."));
        if (!admiteSeguimiento(evento)) {
            throw new ReglaNegocioException("El sismo está cerrado o eliminado y no admite nuevos seguimientos.");
        }
        Seguimiento seguimiento = new Seguimiento();
        seguimiento.setEvento(evento);
        seguimiento.setResponsable(responsable(form.getResponsableId()));
        copiar(form, seguimiento);
        seguimiento.setCreacionFecha(LocalDateTime.now());
        seguimiento.setCreacionUsuario(actor);
        seguimientoRepository.save(seguimiento);
        actualizarEstadoDelEvento(evento, seguimiento.getEstado(), actor);
        return seguimiento;
    }

    /** El sismo de un seguimiento no se cambia. */
    @Transactional
    public Seguimiento actualizar(int id, SeguimientoForm form, String actor) {
        Seguimiento seguimiento = buscarPorId(id);
        Evento evento = seguimiento.getEvento();
        if ("INACTIVO".equals(evento.getEstado())) {
            throw new ReglaNegocioException("El sismo fue eliminado: su seguimiento ya no se puede modificar.");
        }
        // El responsable actual se conserva aunque su cuenta se haya desactivado después.
        if (form.getResponsableId() != seguimiento.getResponsable().getId()) {
            seguimiento.setResponsable(responsable(form.getResponsableId()));
        }
        copiar(form, seguimiento);
        seguimiento.setActualizacionFecha(LocalDateTime.now());
        seguimiento.setActualizacionUsuario(actor);
        boolean esElUltimo = seguimientoRepository.findFirstByEvento_IdOrderByIdDesc(evento.getId())
                .map(ultimo -> ultimo.getId() == id).orElse(false);
        if (esElUltimo) actualizarEstadoDelEvento(evento, seguimiento.getEstado(), actor);
        return seguimiento;
    }

    public boolean admiteSeguimiento(Evento evento) {
        return !"INACTIVO".equals(evento.getEstado()) && !"CERRADO".equals(evento.getEstado());
    }

    private boolean puedeSerResponsable(Usuario usuario) {
        return "ACTIVO".equals(usuario.getEstado()) && !"CONSULTA".equals(usuario.getRol().getCodigo());
    }

    private Usuario responsable(int id) {
        return usuarioRepository.findById(id).filter(this::puedeSerResponsable)
                .orElseThrow(() -> new ReglaNegocioException("El responsable debe ser una cuenta activa y que no sea de solo consulta."));
    }

    private void copiar(SeguimientoForm form, Seguimiento seguimiento) {
        seguimiento.setEstado(form.getEstado());
        seguimiento.setObservaciones(form.getObservaciones().trim());
        String acciones = form.getAcciones() == null ? "" : form.getAcciones().trim();
        seguimiento.setAcciones(acciones.isEmpty() ? null : acciones);
    }

    private void actualizarEstadoDelEvento(Evento evento, String estado, String actor) {
        if (estado.equals(evento.getEstado())) return;
        evento.setEstado(estado);
        evento.setActualizacionFecha(LocalDateTime.now());
        evento.setActualizacionUsuario(actor);
        eventoRepository.save(evento);
    }
}
