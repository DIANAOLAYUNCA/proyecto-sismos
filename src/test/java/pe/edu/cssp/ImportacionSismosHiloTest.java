package pe.edu.cssp;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import pe.edu.cssp.config.HilosConfig;
import pe.edu.cssp.entity.AfectacionNivel;
import pe.edu.cssp.entity.Estacion;
import pe.edu.cssp.entity.ImportacionHistorico;
import pe.edu.cssp.entity.Rol;
import pe.edu.cssp.entity.TipoAlerta;
import pe.edu.cssp.entity.Ubicacion;
import pe.edu.cssp.entity.Usuario;
import pe.edu.cssp.repository.EventoRepository;
import pe.edu.cssp.repository.ImportacionHistoricoRepository;
import pe.edu.cssp.repository.UsuarioRepository;
import pe.edu.cssp.service.ImportacionSismosService;
import pe.edu.cssp.service.importacion.ProgresoImportacion;

/**
 * Importación del histórico de sismos en un hilo de fondo. No es transaccional (a diferencia de BaseDatosTest):
 * el hilo de fondo usa sus propias transacciones y solo ve datos ya confirmados.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(AutenticacionPruebas.class)
class ImportacionSismosHiloTest {
    private static final AtomicInteger SECUENCIA = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired ImportacionSismosService service;
    @Autowired EventoRepository eventos;
    @Autowired ImportacionHistoricoRepository historicos;
    @Autowired UsuarioRepository usuarios;
    @Autowired PlatformTransactionManager transactionManager;
    @PersistenceContext EntityManager em;

    private String sufijo;

    @BeforeEach
    void catalogos() {
        sufijo = "H" + SECUENCIA.incrementAndGet() + "-" + System.nanoTime() % 100000;
        new TransactionTemplate(transactionManager).executeWithoutResult(t -> {
            if (usuarios.findByUsuarioAndEstado("admin", "ACTIVO").isEmpty()) {
                Rol rol = new Rol();
                rol.setNombre("Administrador"); rol.setCodigo("ADMIN-HILO");
                rol.setCreacionFecha(LocalDateTime.now()); rol.setCreacionUsuario("prueba");
                em.persist(rol);
                Usuario u = new Usuario();
                u.setNombres("Admin"); u.setApellidos("Pruebas"); u.setEmail("admin-hilo@cssp.pe"); u.setUsuario("admin");
                u.setPasswordHash("x"); u.setRol(rol); u.setEstado("ACTIVO");
                u.setCreacionFecha(LocalDateTime.now()); u.setCreacionUsuario("prueba");
                em.persist(u);
            }
            Ubicacion ub = new Ubicacion();
            ub.setCodigo("U" + sufijo); ub.setNombre("Ubicación " + sufijo); ub.setTipo("DEPARTAMENTO"); ub.setEstado("ACTIVO");
            ub.setCreacionFecha(LocalDateTime.now()); ub.setCreacionUsuario("prueba");
            em.persist(ub);
            Estacion es = new Estacion();
            es.setCodigo("E" + sufijo); es.setNombre("Estación " + sufijo); es.setUbicacion(ub);
            es.setLatitud(new BigDecimal("-16.4")); es.setLongitud(new BigDecimal("-71.5"));
            es.setInstalacionFecha(LocalDate.of(2020, 1, 1)); es.setEstado("ACTIVA");
            es.setCreacionFecha(LocalDateTime.now()); es.setCreacionUsuario("prueba");
            em.persist(es);
            TipoAlerta a = new TipoAlerta();
            a.setCodigo("A" + sufijo); a.setNombre("Alerta " + sufijo); a.setColor("VERDE"); a.setPrioridad(1); a.setEstado("ACTIVO");
            a.setCreacionFecha(LocalDateTime.now()); a.setCreacionUsuario("prueba");
            em.persist(a);
            AfectacionNivel n = new AfectacionNivel();
            n.setCodigo("N" + sufijo); n.setNombre("Nivel " + sufijo);
            n.setCreacionFecha(LocalDateTime.now()); n.setCreacionUsuario("prueba");
            em.persist(n);
        });
    }

    private byte[] csv(String... filas) {
        StringBuilder texto = new StringBuilder(String.join(",", ImportacionSismosService.COLUMNAS)).append('\n');
        for (String fila : filas) texto.append(fila).append('\n');
        return texto.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String fila(String codigo, String magnitud) {
        return codigo + ",2023-05-10 08:30," + magnitud + ",35,-16.4,-71.5,A 10 km al norte de Arequipa,E" + sufijo
                + ",U" + sufijo + ",A" + sufijo + ",N" + sufijo + ",CERRADO";
    }

    private ProgresoImportacion esperar(ProgresoImportacion progreso) throws InterruptedException {
        long limite = System.currentTimeMillis() + 15_000;
        while (!progreso.isTerminado() && System.currentTimeMillis() < limite) Thread.sleep(50);
        assertTrue(progreso.isTerminado(), "la importación debió terminar");
        return progreso;
    }

    @Test
    void elHistoricoSeImportaEnUnHiloDeFondoYQuedaRegistrado() throws Exception {
        byte[] archivo = csv(fila("HIS-" + sufijo + "-1", "4.5"), fila("HIS-" + sufijo + "-2", "5.8"),
                fila("HIS-" + sufijo + "-3", "abc"), fila("HIS-" + sufijo + "-1", "4.0"));

        ProgresoImportacion progreso = esperar(service.iniciar("prueba.csv", archivo, "admin"));

        assertThat(progreso.getHilo()).startsWith(HilosConfig.PREFIJO);
        assertNotEquals(Thread.currentThread().getName(), progreso.getHilo(), "se procesa en otro hilo");
        assertEquals(4, progreso.getProcesadas());
        assertEquals(100, progreso.getPorcentaje());
        assertEquals(2, progreso.getImportadas());
        assertEquals(2, progreso.getRechazadas());
        assertEquals(ProgresoImportacion.Estado.CON_ERRORES, progreso.getEstado());
        assertTrue(progreso.getErrores().stream().anyMatch(e -> e.contains("La magnitud debe ser un número")));
        assertTrue(progreso.getErrores().stream().anyMatch(e -> e.contains("repetido dentro del archivo")));
        assertTrue(eventos.existsByCodigoIgnoreCase("HIS-" + sufijo + "-2"));

        ImportacionHistorico h = historicos.findById(progreso.getId()).orElseThrow();
        assertEquals("CON_ERRORES", h.getEstado());
        assertEquals(4, h.getTotalRegistros());
        assertEquals(2, h.getRegistrosProcesados());
        assertEquals(2, h.getRegistrosError());
        assertNotNull(h.getFechaFin());

        // Repetir la carga no duplica: las filas válidas ya existen y se omiten.
        ProgresoImportacion otra = esperar(service.iniciar("prueba.csv", csv(fila("HIS-" + sufijo + "-1", "4.5")), "admin"));
        assertEquals(1, otra.getOmitidas());
        assertEquals(0, otra.getImportadas());
        assertEquals(ProgresoImportacion.Estado.COMPLETADO, otra.getEstado());
        assertEquals("COMPLETADO", historicos.findById(otra.getId()).orElseThrow().getEstado());
    }

    @Test
    void variasImportacionesCorrenEnParaleloSinMezclarSusContadores() throws Exception {
        ProgresoImportacion a = service.iniciar("a.csv", csv(fila("PA-" + sufijo + "-1", "4.1"), fila("PA-" + sufijo + "-2", "4.2")), "admin");
        ProgresoImportacion b = service.iniciar("b.csv", csv(fila("PB-" + sufijo + "-1", "4.3")), "admin");
        ProgresoImportacion c = service.iniciar("c.csv", csv(fila("PC-" + sufijo + "-1", "4.4"), fila("PC-" + sufijo + "-2", "0")), "admin");
        esperar(a); esperar(b); esperar(c);
        assertEquals(2, a.getImportadas());
        assertEquals(1, b.getImportadas());
        assertEquals(1, c.getImportadas());
        assertEquals(1, c.getRechazadas());
    }

    @Test
    void laPaginaLanzaLaImportacionYElEstadoSeConsultaComoJson() throws Exception {
        MockMultipartFile archivo = new MockMultipartFile("archivo", "web.csv", "text/csv", csv(fila("WEB-" + sufijo, "4.9")));
        String destino = mvc.perform(multipart("/importacion/sismos").file(archivo))
                .andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl();
        assertNotNull(destino);
        assertTrue(destino.startsWith("/importacion/sismos?id="));
        int id = Integer.parseInt(destino.substring(destino.indexOf('=') + 1));
        esperar(service.progreso(id).orElseThrow());

        mvc.perform(get("/importacion/sismos/{id}/estado", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("COMPLETADO"))
                .andExpect(jsonPath("$.porcentaje").value(100))
                .andExpect(jsonPath("$.importadas").value(1))
                .andExpect(jsonPath("$.hilo", startsWith(HilosConfig.PREFIJO)));
        mvc.perform(get("/importacion/sismos").param("id", "" + id)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Importación #" + id + ": web.csv")))
                .andExpect(content().string(containsString("Historial de importaciones")));
        mvc.perform(get("/importacion/sismos/{id}/estado", 999999)).andExpect(status().isNotFound());
    }

    @Test
    void unArchivoSinLasColumnasNoLanzaElHilo() throws Exception {
        long antes = historicos.count();
        MockMultipartFile malo = new MockMultipartFile("archivo", "malo.csv", "text/csv",
                "codigo,magnitud\nX,4\n".getBytes(StandardCharsets.UTF_8));
        mvc.perform(multipart("/importacion/sismos").file(malo))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("error", containsString("Al archivo le faltan columnas")));
        assertEquals(antes, historicos.count());
    }

    @Test
    void soloElAdministradorPuedeImportar() throws Exception {
        mvc.perform(get("/importacion/sismos").with(user("invitado").roles("CONSULTA"))).andExpect(status().isForbidden());
    }

    private static org.assertj.core.api.AbstractStringAssert<?> assertThat(String valor) {
        return org.assertj.core.api.Assertions.assertThat(valor);
    }
}
