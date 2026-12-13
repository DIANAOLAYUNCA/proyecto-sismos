package pe.edu.cssp.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.cssp.entity.Estacion;
import pe.edu.cssp.entity.Distrito;
import pe.edu.cssp.entity.Ubicacion;
import pe.edu.cssp.repository.EstacionRepository;
import pe.edu.cssp.repository.UbicacionRepository;
import pe.edu.cssp.web.error.RecursoNoEncontradoException;
import pe.edu.cssp.web.error.ReglaNegocioException;
import pe.edu.cssp.web.form.EstacionForm;

@Service
public class EstacionService {
    private final EstacionRepository estacionRepository;
    private final UbicacionRepository ubicacionRepository;
    private final DistritoService distritoService;

    public EstacionService(EstacionRepository estacionRepository, UbicacionRepository ubicacionRepository,
                           DistritoService distritoService) {
        this.estacionRepository = estacionRepository;
        this.ubicacionRepository = ubicacionRepository;
        this.distritoService = distritoService;
    }

    @Transactional(readOnly = true)
    public List<Distrito> distritosDisponibles(Integer ubicacionId) { return distritoService.opcionesPorUbicacion(ubicacionId); }

    @Transactional(readOnly = true)
    public List<Estacion> listar() { return estacionRepository.listar(); }

    /** Consulta paginada hecha en la base de datos; los filtros vacíos no restringen. */
    @Transactional(readOnly = true)
    public Page<Estacion> buscar(String texto, String estado, Integer ubicacionId, Pageable pageable) {
        return estacionRepository.buscar(texto == null ? "" : texto.trim(), estado == null ? "" : estado.trim(),
                ubicacionId == null ? 0 : ubicacionId, pageable);
    }

    @Transactional(readOnly = true)
    public List<Ubicacion> ubicacionesActivas() { return ubicacionRepository.findByEstadoOrderByCodigoAsc("ACTIVO"); }

    @Transactional(readOnly = true)
    public Estacion buscarPorId(int id) {
        return estacionRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("No existe la estación solicitada."));
    }

    @Transactional
    public Estacion registrar(EstacionForm form) {
        String codigo = form.getCodigo().trim().toUpperCase(Locale.ROOT);
        if (estacionRepository.existsByCodigoIgnoreCase(codigo)) {
            throw new ReglaNegocioException("El código de la estación ya está registrado.");
        }
        Estacion estacion = new Estacion();
        estacion.setCreacionFecha(LocalDateTime.now());
        estacion.setCreacionUsuario("sistema");
        completar(estacion, form, codigo);
        return estacionRepository.save(estacion);
    }

    @Transactional
    public Estacion actualizar(int id, EstacionForm form) {
        Estacion estacion = buscarPorId(id);
        String codigo = form.getCodigo().trim().toUpperCase(Locale.ROOT);
        estacionRepository.findByCodigoIgnoreCase(codigo).ifPresent(otra -> {
            if (otra.getId() != id) throw new ReglaNegocioException("El código ya pertenece a otra estación.");
        });
        estacion.setActualizacionFecha(LocalDateTime.now());
        estacion.setActualizacionUsuario("sistema");
        completar(estacion, form, codigo);
        return estacionRepository.save(estacion);
    }

    @Transactional
    public void eliminar(int id) {
        Estacion estacion = buscarPorId(id);
        if ("INACTIVA".equals(estacion.getEstado())) {
            throw new ReglaNegocioException("La estación ya fue dada de baja.");
        }
        estacion.setEstado("INACTIVA");
        estacion.setActualizacionFecha(LocalDateTime.now());
        estacion.setActualizacionUsuario("sistema");
        estacionRepository.save(estacion);
    }

    private void completar(Estacion estacion, EstacionForm form, String codigo) {
        LocalDate instalacion;
        try {
            instalacion = LocalDate.parse(form.getInstalacionFecha());
        } catch (DateTimeParseException ex) {
            throw new ReglaNegocioException("La fecha de instalación no es válida.");
        }
        if (instalacion.isAfter(LocalDate.now())) {
            throw new ReglaNegocioException("La instalación no puede ser una fecha futura.");
        }
        Ubicacion ubicacion = ubicacionRepository.findById(form.getUbicacionId())
                .filter(u -> "ACTIVO".equals(u.getEstado()))
                .orElseThrow(() -> new ReglaNegocioException("Seleccione una ubicación activa."));
        estacion.setCodigo(codigo);
        estacion.setNombre(form.getNombre().trim());
        estacion.setDireccion(form.getDireccion() == null || form.getDireccion().isBlank() ? null : form.getDireccion().trim());
        estacion.setUbicacion(ubicacion);
        estacion.setDistrito(distritoService.elegir(form.getDistritoId(), ubicacion, estacion.getDistrito()));
        estacion.setLatitud(form.getLatitud());
        estacion.setLongitud(form.getLongitud());
        estacion.setInstalacionFecha(instalacion);
        estacion.setEstado(form.getEstado());
    }
}