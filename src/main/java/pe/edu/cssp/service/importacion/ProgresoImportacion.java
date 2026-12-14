package pe.edu.cssp.service.importacion;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Avance de una importación del histórico de sismos.
 *
 * <p>Lo escribe el hilo de fondo y lo leen, al mismo tiempo, las peticiones de la página que dibuja la
 * barra de progreso. Por eso los contadores son {@link AtomicInteger}, los campos que cambian son
 * {@code volatile} y la lista de errores es concurrente: cada lectura ve un valor actualizado sin bloquear
 * al hilo que importa.</p>
 */
public class ProgresoImportacion {
    public enum Estado { EN_COLA, EN_PROCESO, COMPLETADO, CON_ERRORES }

    private static final int MAX_ERRORES = 100;

    private final int id;
    private final String archivo;
    private final String usuario;
    private final int total;
    private final LocalDateTime creado = LocalDateTime.now();
    private final AtomicInteger procesadas = new AtomicInteger();
    private final AtomicInteger importadas = new AtomicInteger();
    private final AtomicInteger omitidas = new AtomicInteger();
    private final AtomicInteger rechazadas = new AtomicInteger();
    private final List<String> errores = new CopyOnWriteArrayList<>();
    private volatile Estado estado = Estado.EN_COLA;
    private volatile String hilo;
    private volatile LocalDateTime inicio;
    private volatile LocalDateTime fin;
    private volatile boolean abortada;

    public ProgresoImportacion(int id, String archivo, String usuario, int total) {
        this.id = id;
        this.archivo = archivo;
        this.usuario = usuario;
        this.total = total;
    }

    public void iniciar(String nombreHilo) {
        hilo = nombreHilo;
        inicio = LocalDateTime.now();
        estado = Estado.EN_PROCESO;
    }

    /** El hilo recorrió todas las filas. Todavía no se informa como terminada: falta guardar el historial. */
    public void finDelTrabajo() {
        fin = LocalDateTime.now();
    }

    /** Estado con el que quedará la importación. Sin {@code fin} significa que el hilo se cortó antes de acabar. */
    public Estado estadoFinal() {
        return !abortada && fin != null && rechazadas.get() == 0 ? Estado.COMPLETADO : Estado.CON_ERRORES;
    }

    /** Publica el estado final; se llama cuando el historial ya está guardado. */
    public void terminar() {
        estado = estadoFinal();
    }

    public void importada() { importadas.incrementAndGet(); procesadas.incrementAndGet(); }
    public void omitida() { omitidas.incrementAndGet(); procesadas.incrementAndGet(); }

    public void rechazada(int linea, String motivo) {
        rechazadas.incrementAndGet();
        procesadas.incrementAndGet();
        error(linea, motivo);
    }

    /** Un lote que no se pudo guardar: sus filas ya se contaron como importadas y pasan a rechazadas. */
    public void loteFallido(int filas, int primeraLinea, int ultimaLinea, String motivo) {
        importadas.addAndGet(-filas);
        rechazadas.addAndGet(filas);
        error(primeraLinea, "No se pudo guardar el lote de las líneas " + primeraLinea + " a " + ultimaLinea + ": " + motivo);
    }

    /** Error que detiene la importación: las filas que faltaban se cuentan como rechazadas. */
    public void abortar(String motivo) {
        int faltan = total - procesadas.get();
        if (faltan > 0) {
            rechazadas.addAndGet(faltan);
            procesadas.addAndGet(faltan);
        }
        error(0, "La importación se detuvo: " + motivo);
        fin = LocalDateTime.now();
        abortada = true;
    }

    private void error(int linea, String motivo) {
        if (errores.size() < MAX_ERRORES) errores.add(linea > 0 ? "Línea " + linea + ": " + motivo : motivo);
    }

    public int getId() { return id; }
    public String getArchivo() { return archivo; }
    public String getUsuario() { return usuario; }
    public int getTotal() { return total; }
    public int getProcesadas() { return procesadas.get(); }
    public int getImportadas() { return importadas.get(); }
    public int getOmitidas() { return omitidas.get(); }
    public int getRechazadas() { return rechazadas.get(); }
    public List<String> getErrores() { return List.copyOf(errores); }
    public Estado getEstado() { return estado; }
    public String getHilo() { return hilo; }
    public LocalDateTime getCreado() { return creado; }
    public LocalDateTime getInicio() { return inicio; }
    public LocalDateTime getFin() { return fin; }
    public boolean isTerminado() { return estado == Estado.COMPLETADO || estado == Estado.CON_ERRORES; }

    public int getPorcentaje() {
        return total == 0 ? 100 : (int) Math.min(100, procesadas.get() * 100L / total);
    }

    /** Segundos de trabajo del hilo (hasta ahora si sigue en curso). */
    public double getSegundos() {
        if (inicio == null) return 0;
        LocalDateTime hasta = fin == null ? LocalDateTime.now() : fin;
        return Duration.between(inicio, hasta).toMillis() / 1000.0;
    }
}
