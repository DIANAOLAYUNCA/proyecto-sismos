package pe.edu.cssp;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import pe.edu.cssp.entity.Evento;
import pe.edu.cssp.entity.Rol;
import pe.edu.cssp.entity.Seguimiento;
import pe.edu.cssp.entity.Usuario;
import pe.edu.cssp.repository.SeguimientoRepository;
import pe.edu.cssp.repository.UsuarioRepository;

/** Seguimiento de sismos: registro, edición, estado del sismo y permisos. */
@AutoConfigureMockMvc
class SeguimientosModuloTest extends BaseDatosTest {
    @Autowired MockMvc mvc;
    @Autowired EntityManager em;
    @Autowired UsuarioRepository usuarios;
    @Autowired SeguimientoRepository seguimientos;

    private Usuario responsable;
    private Usuario consulta;

    @BeforeEach
    void cuentas() {
        // MockMvc entra como "admin" (AutenticacionPruebas).
        responsable = cuenta("seg.analista", "ANALISTA-SEG");
        consulta = cuenta("seg.consulta", "CONSULTA");
        em.flush();
    }

    @Test
    void alRegistrarElSismoTomaElEstadoDelSeguimiento() throws Exception {
        Evento evento = evento("REGISTRADO", nivel());

        mvc.perform(alta(evento, responsable, "EN_EVALUACION", "Primera revisión"))
                .andExpect(status().is3xxRedirection());

        Seguimiento creado = seguimientos.findByEvento_IdOrderByIdDesc(evento.getId()).get(0);
        assertEquals("Primera revisión", creado.getObservaciones());
        assertEquals("admin", creado.getCreacionUsuario());
        assertEquals("EN_EVALUACION", evento.getEstado());

        mvc.perform(get("/seguimientos")).andExpect(status().isOk())
                .andExpect(content().string(containsString(evento.getCodigo())));
        mvc.perform(get("/seguimientos/" + creado.getId())).andExpect(status().isOk())
                .andExpect(content().string(containsString("Primera revisión")));
        mvc.perform(get("/eventos/" + evento.getId())).andExpect(status().isOk())
                .andExpect(content().string(containsString("Primera revisión")));
    }

    @Test
    void soloElUltimoSeguimientoCambiaElEstadoDelSismo() throws Exception {
        Evento evento = evento("REGISTRADO", nivel());
        mvc.perform(alta(evento, responsable, "EN_EVALUACION", "Uno"));
        mvc.perform(alta(evento, responsable, "EN_SEGUIMIENTO", "Dos"));
        Seguimiento primero = seguimientos.findByEvento_IdOrderByIdDesc(evento.getId()).get(1);

        mvc.perform(edicion(primero, "CERRADO", "Uno corregido")).andExpect(status().is3xxRedirection());

        assertEquals("Uno corregido", primero.getObservaciones());
        assertEquals("EN_SEGUIMIENTO", evento.getEstado());
    }

    @Test
    void unSismoCerradoOEliminadoNoAdmiteSeguimientos() throws Exception {
        for (String estado : new String[] {"CERRADO", "INACTIVO"}) {
            Evento evento = evento(estado, nivel());
            mvc.perform(alta(evento, responsable, "EN_SEGUIMIENTO", "No debe guardarse")).andExpect(status().isOk())
                    .andExpect(content().string(containsString("no admite nuevos seguimientos")));
            assertTrue(seguimientos.findByEvento_IdOrderByIdDesc(evento.getId()).isEmpty());
        }
    }

    @Test
    void seValidanLosDatosYElResponsable() throws Exception {
        Evento evento = evento("REGISTRADO", nivel());
        mvc.perform(alta(evento, responsable, "EN_EVALUACION", " "))
                .andExpect(content().string(containsString("Las observaciones son obligatorias.")));
        mvc.perform(alta(evento, consulta, "EN_EVALUACION", "Texto"))
                .andExpect(content().string(containsString("no sea de solo consulta")));
        assertTrue(seguimientos.findByEvento_IdOrderByIdDesc(evento.getId()).isEmpty());
    }

    @Test
    void cadaRolHaceSoloLoQueTienePermitido() throws Exception {
        Evento evento = evento("REGISTRADO", nivel());
        mvc.perform(alta(evento, responsable, "EN_EVALUACION", "Inicial"));
        int id = seguimientos.findByEvento_IdOrderByIdDesc(evento.getId()).get(0).getId();
        RequestPostProcessor analista = user("a").authorities(() -> "SEGUIMIENTO_LEER", () -> "SEGUIMIENTO_ACTUALIZAR");
        RequestPostProcessor lector = user("l").authorities(() -> "SEGUIMIENTO_LEER");

        mvc.perform(get("/seguimientos/" + id + "/editar").with(analista)).andExpect(status().isOk());
        mvc.perform(get("/seguimientos/nuevo").with(analista)).andExpect(status().isForbidden());
        mvc.perform(get("/seguimientos").with(lector)).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Registrar seguimiento"))))
                .andExpect(content().string(not(containsString("/seguimientos/" + id + "/editar"))));
        mvc.perform(get("/seguimientos/" + id + "/editar").with(lector)).andExpect(status().isForbidden());
        mvc.perform(get("/seguimientos").with(user("n").roles("NADIE"))).andExpect(status().isForbidden());
    }

    private MockHttpServletRequestBuilder alta(Evento evento, Usuario usuario, String estado, String observaciones) {
        return post("/seguimientos").param("eventoId", "" + evento.getId()).param("responsableId", "" + usuario.getId())
                .param("estado", estado).param("observaciones", observaciones);
    }

    private MockHttpServletRequestBuilder edicion(Seguimiento s, String estado, String observaciones) {
        return post("/seguimientos/" + s.getId() + "/editar").param("eventoId", "" + s.getEvento().getId())
                .param("responsableId", "" + s.getResponsable().getId())
                .param("estado", estado).param("observaciones", observaciones);
    }

    private Usuario cuenta(String username, String codigoRol) {
        Rol rol = new Rol(0, codigoRol, codigoRol, LocalDateTime.now(), "prueba", null, null);
        em.persist(rol);
        Usuario u = new Usuario();
        u.setNombres("Nombre"); u.setApellidos("Apellido"); u.setUsuario(username); u.setEmail(username + "@cssp.gob.pe");
        u.setPasswordHash("x"); u.setRol(rol); u.setEstado("ACTIVO");
        u.setCreacionFecha(LocalDateTime.now()); u.setCreacionUsuario("prueba");
        return usuarios.save(u);
    }
}
