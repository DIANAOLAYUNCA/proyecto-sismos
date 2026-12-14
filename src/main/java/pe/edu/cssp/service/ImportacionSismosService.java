package pe.edu.cssp.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import pe.edu.cssp.entity.AfectacionNivel;
import pe.edu.cssp.entity.Estacion;
import pe.edu.cssp.entity.Evento;
import pe.edu.cssp.entity.ImportacionHistorico;
import pe.edu.cssp.entity.TipoAlerta;
import pe.edu.cssp.entity.Ubicacion;
import pe.edu.cssp.entity.Usuario;
import pe.edu.cssp.repository.AfectacionNivelRepository;
import pe.edu.cssp.repository.EstacionRepository;
import pe.edu.cssp.repository.EventoRepository;
import pe.edu.cssp.repository.ImportacionHistoricoRepository;
import pe.edu.cssp.repository.TipoAlertaRepository;
import pe.edu.cssp.repository.UbicacionRepository;
import pe.edu.cssp.repository.UsuarioRepository;
import pe.edu.cssp.service.importacion.CsvLector;
import pe.edu.cssp.service.importacion.ProgresoImportacion;
import pe.edu.cssp.web.error.ReglaNegocioException;

/**
 * Importación masiva del histórico de sismos en un hilo de fondo.
 *
 * <ol>
 *   <li>En la petición: se lee el CSV, se validan las columnas y se crea el registro en
 *       Importacion_Historico (EN_PROCESO). Esto es rápido.</li>
 *   <li>Se entrega el trabajo al pool {@code importacionExecutor} y la petición termina.</li>
 *   <li>El hilo de fondo valida fila por fila, guarda en lotes de {@value #LOTE} (una transacción por lote)
 *       y actualiza el {@link ProgresoImportacion}, que la página consulta para la barra de progreso.</li>
 *   <li>Al terminar actualiza Importacion_Historico (COMPLETADO o CON_ERRORES).</li>
 * </ol>
 */
@Service
public class ImportacionSismosService {
    public static final List<String> COLUMNAS = List.of("codigo", "fecha_hora", "magnitud", "profundidad", "latitud",
            "longitud", "referencia", "estacion", "ubicacion", "alerta", "nivel", "estado");
    public static final String ARCHIVO_EJEMPLO = "sismos_historico.csv";
    static final int LOTE = 100;

    private static final Logger log = LoggerFactory.getLogger(ImportacionSismosService.class);
    private static final Set<String> ESTADOS = Set.of("REGISTRADO", "EN_EVALUACION", "EN_SEGUIMIENTO", "CERRADO");
    private static final String ESTADO_POR_DEFECTO = "CERRADO";
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm[:ss]");

    private final ExecutorService executor;
    private final TransactionTemplate transaccion;
    private final EventoRepository eventoRepository;
    private final EstacionRepository estacionRepository;
    private final UbicacionRepository ubicacionRepository;
    private final TipoAlertaRepository tipoAlertaRepository;
    private final AfectacionNivelRepository nivelRepository;
    private final UsuarioRepository usuarioRepository;
    private final ImportacionHistoricoRepository historicoRepository;

    /** Avance de cada importación, por id de Importacion_Historico. Lo leen varias peticiones a la vez. */
    private final Map<Integer, ProgresoImportacion> progresos = new ConcurrentHashMap<>();

    public ImportacionSismosService(@Qualifier("importacionExecutor") ExecutorService executor,
                                    PlatformTransactionManager transactionManager,
                                    EventoRepository eventoRepository, EstacionRepository estacionRepository,
                                    UbicacionRepository ubicacionRepository, TipoAlertaRepository tipoAlertaRepository,
                                    AfectacionNivelRepository nivelRepository, UsuarioRepository usuarioRepository,
                                    ImportacionHistoricoRepository historicoRepository) {
        this.executor = executor;
        this.transaccion = new TransactionTemplate(transactionManager);
        this.eventoRepository = eventoRepository;
        this.estacionRepository = estacionRepository;
        this.ubicacionRepository = ubicacionRepository;
        this.tipoAlertaRepository = tipoAlertaRepository;
        this.nivelRepository = nivelRepository;
        this.usuarioRepository = usuarioRepository;
        this.historicoRepository = historicoRepository;
    }

    /** Valida el archivo, registra la importación y la lanza en segundo plano. Devuelve enseguida. */
    public ProgresoImportacion iniciar(String nombreArchivo, byte[] contenido, String username) {
        CsvLector.Contenido csv;
        try {
            csv = CsvLector.leer(new ByteArrayInputStream(contenido));
        } catch (IOException ex) {
            throw new ReglaNegocioException("No se pudo leer el archivo.");
        }
        Map<String, Integer> posiciones = validarEncabezados(csv.getEncabezados());
        if (csv.getFilas().isEmpty()) throw new ReglaNegocioException("El archivo no tiene filas de datos.");
        Usuario usuario = usuarioRepository.findByUsuarioAndEstado(username, "ACTIVO")
                .orElseThrow(() -> new ReglaNegocioException("No se encontró el usuario que inicia la importación."));

        ImportacionHistorico historico = new ImportacionHistorico();
        historico.setUsuario(usuario);
        historico.setNombreArchivo(nombreArchivo);
        historico.setFechaInicio(LocalDateTime.now());
        historico.setTotalRegistros(csv.getFilas().size());
        historico.setRegistrosProcesados(0);
        historico.setRegistrosError(0);
        historico.setEstado("EN_PROCESO");
        historico.setCreacionFecha(LocalDateTime.now());
        historico.setCreacionUsuario(username);
        historico = historicoRepository.save(historico);

        ProgresoImportacion progreso = new ProgresoImportacion(historico.getId(), nombreArchivo, username, csv.getFilas().size());
        progresos.put(progreso.getId(), progreso);
        executor.submit(() -> procesar(progreso, csv, posiciones));
        log.info("Importación {} de {} ({} filas) enviada al pool de hilos", progreso.getId(), nombreArchivo, progreso.getTotal());
        return progreso;
    }

    public ProgresoImportacion iniciarEjemplo(String username) {
        try (InputStream entrada = getClass().getClassLoader().getResourceAsStream("datos/" + ARCHIVO_EJEMPLO)) {
            if (entrada == null) throw new ReglaNegocioException("No se encontró el archivo de ejemplo " + ARCHIVO_EJEMPLO + ".");
            return iniciar(ARCHIVO_EJEMPLO, entrada.readAllBytes(), username);
        } catch (IOException ex) {
            throw new ReglaNegocioException("No se pudo leer el archivo de ejemplo.");
        }
    }

    public Optional<ProgresoImportacion> progreso(int id) { return Optional.ofNullable(progresos.get(id)); }

    public List<ImportacionHistorico> recientes() { return historicoRepository.findTop10ByOrderByIdDesc(); }

    // ------------------------------------------------------------------ trabajo del hilo de fondo

    private void procesar(ProgresoImportacion progreso, CsvLector.Contenido csv, Map<String, Integer> posiciones) {
        progreso.iniciar(Thread.currentThread().getName());
        log.info("Hilo {} inicia la importación {}", progreso.getHilo(), progreso.getId());
        try {
            Catalogos catalogos = new Catalogos();
            Set<String> existentes = new HashSet<>();
            eventoRepository.codigos().forEach(c -> existentes.add(clave(c)));
            Set<String> vistos = new HashSet<>();
            List<Evento> lote = new ArrayList<>();
            int primeraLineaLote = 0;
            for (CsvLector.Fila fila : csv.getFilas()) {
                Map<String, String> c = campos(posiciones, fila);
                String codigo = clave(c.get("codigo"));
                List<String> errores = new ArrayList<>();
                Evento evento = crear(c, catalogos, errores);
                if (fila.getValores().size() != csv.getEncabezados().size()) {
                    progreso.rechazada(fila.getLinea(), "Se esperaban " + csv.getEncabezados().size() + " columnas y la fila tiene "
                            + fila.getValores().size() + ".");
                } else if (!errores.isEmpty()) {
                    progreso.rechazada(fila.getLinea(), String.join(" ", errores));
                } else if (vistos.contains(codigo)) {
                    progreso.rechazada(fila.getLinea(), "El código " + c.get("codigo") + " está repetido dentro del archivo.");
                } else if (existentes.contains(codigo)) {
                    vistos.add(codigo);
                    progreso.omitida();
                } else {
                    vistos.add(codigo);
                    if (lote.isEmpty()) primeraLineaLote = fila.getLinea();
                    lote.add(evento);
                    progreso.importada();
                }
                if (lote.size() == LOTE) {
                    guardar(progreso, lote, primeraLineaLote, fila.getLinea());
                    lote = new ArrayList<>();
                }
            }
            if (!lote.isEmpty()) guardar(progreso, lote, primeraLineaLote, csv.getFilas().get(csv.getFilas().size() - 1).getLinea());
            progreso.finDelTrabajo();
        } catch (RuntimeException ex) {
            log.error("La importación {} falló", progreso.getId(), ex);
            progreso.abortar(ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
        } finally {
            cerrarHistorico(progreso);
            progreso.terminar();
            log.info("Hilo {} terminó la importación {}: {} importadas, {} omitidas, {} rechazadas en {} s",
                    progreso.getHilo(), progreso.getId(), progreso.getImportadas(), progreso.getOmitidas(),
                    progreso.getRechazadas(), progreso.getSegundos());
        }
    }

    /** Cada lote se guarda en su propia transacción: un lote con error no deshace los anteriores. */
    private void guardar(ProgresoImportacion progreso, List<Evento> lote, int primeraLinea, int ultimaLinea) {
        try {
            transaccion.executeWithoutResult(estado -> eventoRepository.saveAll(lote));
        } catch (RuntimeException ex) {
            log.warn("No se pudo guardar el lote {}-{} de la importación {}", primeraLinea, ultimaLinea, progreso.getId(), ex);
            progreso.loteFallido(lote.size(), primeraLinea, ultimaLinea, "error de base de datos");
        }
    }

    private void cerrarHistorico(ProgresoImportacion progreso) {
        try {
            transaccion.executeWithoutResult(estado -> historicoRepository.findById(progreso.getId()).ifPresent(h -> {
                h.setFechaFin(progreso.getFin() == null ? LocalDateTime.now() : progreso.getFin());
                h.setRegistrosProcesados(progreso.getImportadas() + progreso.getOmitidas());
                h.setRegistrosError(progreso.getRechazadas());
                h.setEstado(progreso.estadoFinal() == ProgresoImportacion.Estado.COMPLETADO ? "COMPLETADO" : "CON_ERRORES");
                h.setDetalleErrores(progreso.getErrores().isEmpty() ? null : String.join("\n", progreso.getErrores()));
                h.setActualizacionFecha(LocalDateTime.now());
                h.setActualizacionUsuario(progreso.getUsuario());
                historicoRepository.save(h);
            }));
        } catch (RuntimeException ex) {
            log.error("No se pudo actualizar Importacion_Historico {}", progreso.getId(), ex);
        }
    }

    /** Catálogos en memoria (por código) para no consultar la base de datos en cada fila. */
    private final class Catalogos {
        final Map<String, Estacion> estaciones = indice(estacionRepository.findAll(), Estacion::getCodigo);
        final Map<String, Ubicacion> ubicaciones = indice(ubicacionRepository.findAll(), Ubicacion::getCodigo);
        final Map<String, TipoAlerta> alertas = indice(tipoAlertaRepository.findAll(), TipoAlerta::getCodigo);
        final Map<String, AfectacionNivel> niveles = indice(nivelRepository.findAll(), AfectacionNivel::getCodigo);
    }

    private <T> Map<String, T> indice(List<T> registros, Function<T, String> codigo) {
        Map<String, T> mapa = new HashMap<>();
        for (T registro : registros) mapa.put(clave(codigo.apply(registro)), registro);
        return mapa;
    }

    private Evento crear(Map<String, String> c, Catalogos catalogos, List<String> errores) {
        String codigo = c.get("codigo");
        if (codigo.isBlank()) errores.add("El código es obligatorio.");
        else if (codigo.length() > 30) errores.add("El código supera los 30 caracteres.");

        LocalDateTime fecha = null;
        try {
            fecha = LocalDateTime.parse(c.get("fecha_hora"), FECHA);
            if (fecha.isAfter(LocalDateTime.now())) errores.add("La fecha no puede ser futura.");
        } catch (DateTimeParseException ex) {
            errores.add("La fecha debe tener el formato aaaa-mm-dd hh:mm.");
        }
        BigDecimal magnitud = numero(c, "magnitud", "La magnitud", new BigDecimal("0.1"), new BigDecimal("10"), errores);
        BigDecimal profundidad = numero(c, "profundidad", "La profundidad", BigDecimal.ZERO, new BigDecimal("800"), errores);
        BigDecimal latitud = numero(c, "latitud", "La latitud", new BigDecimal("-90"), new BigDecimal("90"), errores);
        BigDecimal longitud = numero(c, "longitud", "La longitud", new BigDecimal("-180"), new BigDecimal("180"), errores);
        String referencia = c.get("referencia");
        if (referencia.isBlank()) errores.add("La referencia es obligatoria.");
        else if (referencia.length() > 255) errores.add("La referencia supera los 255 caracteres.");

        Estacion estacion = catalogos.estaciones.get(clave(c.get("estacion")));
        if (estacion == null || !"ACTIVA".equals(estacion.getEstado())) errores.add("La estación " + c.get("estacion") + " no existe o no está activa.");
        Ubicacion ubicacion = catalogos.ubicaciones.get(clave(c.get("ubicacion")));
        if (ubicacion == null || !"ACTIVO".equals(ubicacion.getEstado())) errores.add("La ubicación " + c.get("ubicacion") + " no existe o no está activa.");
        TipoAlerta alerta = catalogos.alertas.get(clave(c.get("alerta")));
        if (alerta == null || !"ACTIVO".equals(alerta.getEstado())) errores.add("El tipo de alerta " + c.get("alerta") + " no existe o no está activo.");
        AfectacionNivel nivel = null;
        if (!c.get("nivel").isBlank()) {
            nivel = catalogos.niveles.get(clave(c.get("nivel")));
            if (nivel == null) errores.add("El nivel de afectación " + c.get("nivel") + " no existe.");
        }
        String estado = c.get("estado").isBlank() ? ESTADO_POR_DEFECTO : c.get("estado").toUpperCase(Locale.ROOT);
        if (!ESTADOS.contains(estado)) errores.add("El estado no es válido (REGISTRADO, EN_EVALUACION, EN_SEGUIMIENTO o CERRADO).");
        if (!errores.isEmpty()) return null;

        Evento evento = new Evento();
        evento.setCodigo(codigo.trim());
        evento.setFechaHora(fecha);
        evento.setMagnitud(magnitud.doubleValue());
        evento.setProfundidad(profundidad.doubleValue());
        evento.setLatitud(latitud.doubleValue());
        evento.setLongitud(longitud.doubleValue());
        evento.setReferencia(referencia.trim());
        evento.setEstacion(estacion);
        evento.setUbicacion(ubicacion);
        evento.setTipoAlerta(alerta);
        evento.setAfectacionNivel(nivel);
        evento.setEstado(estado);
        evento.setCreacionFecha(LocalDateTime.now());
        evento.setCreacionUsuario("importacion");
        return evento;
    }

    private BigDecimal numero(Map<String, String> c, String campo, String etiqueta, BigDecimal minimo, BigDecimal maximo, List<String> errores) {
        try {
            BigDecimal valor = new BigDecimal(c.get(campo).replace(',', '.'));
            if (valor.compareTo(minimo) < 0 || valor.compareTo(maximo) > 0) {
                errores.add(etiqueta + " debe estar entre " + minimo.toPlainString() + " y " + maximo.toPlainString() + ".");
                return null;
            }
            return valor;
        } catch (NumberFormatException ex) {
            errores.add(etiqueta + " debe ser un número.");
            return null;
        }
    }

    private Map<String, Integer> validarEncabezados(List<String> encabezados) {
        if (encabezados.size() == 1 && encabezados.get(0).contains(";")) {
            throw new ReglaNegocioException("El archivo parece usar \";\" como separador. Use comas (CSV estándar).");
        }
        Map<String, Integer> posiciones = new HashMap<>();
        for (int i = 0; i < encabezados.size(); i++) posiciones.putIfAbsent(encabezados.get(i), i);
        List<String> faltantes = COLUMNAS.stream().filter(col -> !posiciones.containsKey(col)).toList();
        if (!faltantes.isEmpty()) {
            throw new ReglaNegocioException("Al archivo le faltan columnas: " + String.join(", ", faltantes)
                    + ". Se esperaban: " + String.join(", ", COLUMNAS) + ".");
        }
        return posiciones;
    }

    private Map<String, String> campos(Map<String, Integer> posiciones, CsvLector.Fila fila) {
        Map<String, String> campos = new HashMap<>();
        posiciones.forEach((nombre, indice) -> campos.put(nombre, indice < fila.getValores().size() ? fila.getValores().get(indice) : ""));
        return campos;
    }

    private static String clave(String codigo) {
        return codigo == null ? "" : codigo.trim().toUpperCase(Locale.ROOT);
    }
}
