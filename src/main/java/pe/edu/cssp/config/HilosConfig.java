package pe.edu.cssp.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Programación concurrente: pool de hilos para las importaciones masivas del histórico de sismos.
 *
 * <p>Por qué: importar miles de sismos dentro de la petición HTTP dejaría el navegador esperando
 * (y podría vencer el tiempo de espera). El controlador entrega el trabajo a este pool y responde
 * al instante; un hilo de fondo procesa el archivo y publica su avance, que la página consulta
 * para mostrar la barra de progreso.</p>
 *
 * <p>El pool es fijo de {@value #HILOS} hilos: como mucho se procesan dos archivos a la vez y los demás
 * esperan en cola, así un exceso de importaciones no agota las conexiones a la base de datos.</p>
 */
@Configuration
public class HilosConfig {
    public static final int HILOS = 2;
    public static final String PREFIJO = "importacion-sismos-";

    @Bean(destroyMethod = "shutdown")
    public ExecutorService importacionExecutor() {
        AtomicInteger numero = new AtomicInteger();
        ThreadFactory fabrica = tarea -> {
            Thread hilo = new Thread(tarea, PREFIJO + numero.incrementAndGet());
            hilo.setDaemon(true);
            return hilo;
        };
        return Executors.newFixedThreadPool(HILOS, fabrica);
    }
}
