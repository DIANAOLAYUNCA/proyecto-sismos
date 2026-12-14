package pe.edu.cssp;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import pe.edu.cssp.entity.Modulo;
import pe.edu.cssp.entity.Rol;
import pe.edu.cssp.entity.RolModuloPermiso;
import pe.edu.cssp.entity.Usuario;
import pe.edu.cssp.repository.UsuarioRepository;
import pe.edu.cssp.security.UsuarioDetailsService;
import pe.edu.cssp.service.UsuarioService;
import pe.edu.cssp.web.error.ReglaNegocioException;

/** Gestión de usuarios y permisos por rol (misma matriz que bd/cssp_seed_data.sql). */
@AutoConfigureMockMvc
class UsuariosModuloTest extends BaseDatosTest {
    private static final String CLAVE = "Clave-segura-1";
    private static final String[] MODULOS = {"EVENTO", "ESTACION", "REPORTE", "SEGUIMIENTO", "USUARIO", "DASHBOARD", "IMPORTACION"};

    @Autowired MockMvc mvc;
    @Autowired WebApplicationContext contexto;
    @Autowired EntityManager em;
    @Autowired UsuarioRepository usuarios;
    @Autowired UsuarioService servicio;
    @Autowired UsuarioDetailsService detalles;
    @Autowired PasswordEncoder encoder;

    private final Map<String, Rol> roles = new HashMap<>();

    @BeforeEach
    void rolesPermisosYUsuarios() {
        Map<String, Modulo> modulos = new HashMap<>();
        for (String codigo : MODULOS) {
            Modulo m = new Modulo(0, codigo, codigo, LocalDateTime.now(), "prueba", null, null);
            em.persist(m);
            modulos.put(codigo, m);
        }
        for (String codigo : new String[] {"ADMIN", "ANALISTA", "OPERADOR", "CONSULTA"}) {
            Rol r = new Rol(0, codigo, codigo, LocalDateTime.now(), "prueba", null, null);
            em.persist(r);
            roles.put(codigo, r);
        }
        // crear, leer, actualizar, eliminar
        permiso("ANALISTA", modulos, "EVENTO", "-L--");
        permiso("ANALISTA", modulos, "ESTACION", "-L--");
        permiso("ANALISTA", modulos, "REPORTE", "-L--");
        permiso("ANALISTA", modulos, "DASHBOARD", "-L--");
        permiso("OPERADOR", modulos, "EVENTO", "CLA-");
        permiso("OPERADOR", modulos, "ESTACION", "-L--");
        permiso("OPERADOR", modulos, "REPORTE", "CLA-");
        permiso("OPERADOR", modulos, "IMPORTACION", "CL--");
        permiso("CONSULTA", modulos, "EVENTO", "-L--");
        permiso("CONSULTA", modulos, "ESTACION", "-L--");
        permiso("CONSULTA", modulos, "REPORTE", "-L--");
        permiso("CONSULTA", modulos, "DASHBOARD", "-L--");

        cuenta("u.admin", "ADMIN");
        cuenta("u.analista", "ANALISTA");
        cuenta("u.operador", "OPERADOR");
        cuenta("u.consulta", "CONSULTA");
        em.flush();
    }

    // ---------- Registro ----------

    @Test
    void elAdministradorRegistraUnUsuarioConLaContrasenaCifradaYPuedeIniciarSesion() throws Exception {
        mvc.perform(alta("nueva.cuenta", "nueva@cssp.gob.pe", CLAVE, CLAVE, "OPERADOR"))
                .andExpect(status().is3xxRedirection());

        Usuario creada = usuarios.findByUsuarioIgnoreCase("nueva.cuenta").orElseThrow();
        assertEquals("ACTIVO", creada.getEstado());
        assertEquals("admin", creada.getCreacionUsuario());
        assertNotEquals(CLAVE, creada.getPasswordHash());
        assertTrue(encoder.matches(CLAVE, creada.getPasswordHash()));
        sesionReal().perform(formLogin().user("nueva.cuenta").password(CLAVE)).andExpect(authenticated());
    }

    @Test
    void noSeAceptanDatosRepetidosNiContrasenasInvalidas() throws Exception {
        long antes = usuarios.count();
        mvc.perform(alta("U.ADMIN", "otra@cssp.gob.pe", CLAVE, CLAVE, "CONSULTA"))
                .andExpect(content().string(containsString("Ese nombre de usuario ya está registrado.")));
        mvc.perform(alta("distinto", "u.admin@cssp.gob.pe", CLAVE, CLAVE, "CONSULTA"))
                .andExpect(content().string(containsString("Ese correo ya está registrado.")));
        mvc.perform(alta("distinto", "d@cssp.gob.pe", "corta", "corta", "CONSULTA"))
                .andExpect(content().string(containsString("al menos 8 caracteres")));
        mvc.perform(alta("distinto", "d@cssp.gob.pe", CLAVE, CLAVE + "x", "CONSULTA"))
                .andExpect(content().string(containsString("Las contraseñas no coinciden.")));
        assertEquals(antes, usuarios.count());
    }

    // ---------- Administración ----------

    @Test
    void alEditarSinContrasenaSeConservaLaAnterior() throws Exception {
        Usuario consulta = usuarios.findByUsuarioIgnoreCase("u.consulta").orElseThrow();
        String hashAnterior = consulta.getPasswordHash();
        mvc.perform(post("/usuarios/" + consulta.getId() + "/editar")
                        .param("id", "" + consulta.getId()).param("nombres", "Nombre nuevo").param("apellidos", "Apellido")
                        .param("email", "u.consulta@cssp.gob.pe").param("usuario", "u.consulta")
                        .param("rolId", "" + roles.get("ANALISTA").getId()).param("password", "").param("confirmacion", ""))
                .andExpect(status().is3xxRedirection());

        Usuario editada = usuarios.findById(consulta.getId()).orElseThrow();
        assertEquals("Nombre nuevo", editada.getNombres());
        assertEquals("ANALISTA", editada.getRol().getCodigo());
        assertEquals(hashAnterior, editada.getPasswordHash());
    }

    @Test
    void unaCuentaDesactivadaNoPuedeIniciarSesionYAlActivarlaSi() throws Exception {
        Usuario consulta = usuarios.findByUsuarioIgnoreCase("u.consulta").orElseThrow();
        mvc.perform(post("/usuarios/" + consulta.getId() + "/estado").param("activar", "false"))
                .andExpect(redirectedUrl("/usuarios"));
        sesionReal().perform(formLogin().user("u.consulta").password(CLAVE)).andExpect(unauthenticated());

        mvc.perform(post("/usuarios/" + consulta.getId() + "/estado").param("activar", "true"));
        sesionReal().perform(formLogin().user("u.consulta").password(CLAVE)).andExpect(authenticated());
    }

    @Test
    void alDesactivarUnaCuentaSeCierraSuSesionAbierta() throws Exception {
        MockMvc real = sesionReal();
        MockHttpSession sesion = (MockHttpSession) real.perform(formLogin().user("u.operador").password(CLAVE))
                .andExpect(authenticated()).andReturn().getRequest().getSession(false);
        real.perform(get("/eventos").session(sesion)).andExpect(status().isOk());

        servicio.cambiarEstado(usuarios.findByUsuarioIgnoreCase("u.operador").orElseThrow().getId(), false, "admin");

        real.perform(get("/eventos").session(sesion)).andExpect(redirectedUrl("/login?expirada"));
    }

    @Test
    void nadieSeQuitaSuPropioAccesoNiSeQuedaElSistemaSinAdministrador() {
        int admin = usuarios.findByUsuarioIgnoreCase("u.admin").orElseThrow().getId();
        assertThrows(ReglaNegocioException.class, () -> servicio.cambiarEstado(admin, false, "u.admin"));
        ReglaNegocioException ultimo = assertThrows(ReglaNegocioException.class,
                () -> servicio.cambiarEstado(admin, false, "otra.persona"));
        assertTrue(ultimo.getMessage().contains("al menos un administrador"));
        assertEquals("ACTIVO", usuarios.findById(admin).orElseThrow().getEstado());
    }

    // ---------- Roles ----------

    @Test
    void soloElAdministradorEntraALaGestionDeUsuarios() throws Exception {
        mvc.perform(como("u.admin", "/usuarios")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Registrar usuario")));
        mvc.perform(como("u.admin", "/usuarios/roles")).andExpect(status().isOk());
        mvc.perform(como("u.admin", "/usuarios/nuevo")).andExpect(status().isOk());
        for (String cuenta : new String[] {"u.analista", "u.operador", "u.consulta"}) {
            mvc.perform(como(cuenta, "/usuarios")).andExpect(status().isForbidden());
            mvc.perform(como(cuenta, "/usuarios/nuevo")).andExpect(status().isForbidden());
            mvc.perform(post("/usuarios").with(user(detalles.loadUserByUsername(cuenta))).with(csrf()))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void elOperadorRegistraSismosPeroNoEliminaNiVeElDashboard() throws Exception {
        String sismo = "/eventos/" + evento("REGISTRADO", nivel()).getId();
        mvc.perform(como("u.operador", "/eventos")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Nuevo sismo")))
                .andExpect(content().string(containsString("title=\"Editar registro\"")))
                .andExpect(content().string(not(containsString("title=\"Eliminar registro\""))))
                .andExpect(content().string(not(containsString("data-ruta=\"/reportes\""))))
                .andExpect(content().string(not(containsString("data-ruta=\"/usuarios\""))));
        mvc.perform(como("u.operador", "/eventos/nuevo")).andExpect(status().isOk());
        mvc.perform(como("u.operador", sismo + "/editar")).andExpect(status().isOk());
        mvc.perform(como("u.operador", sismo + "/eliminar")).andExpect(status().isForbidden());
        mvc.perform(como("u.operador", "/dashboard")).andExpect(status().isForbidden());
        mvc.perform(como("u.operador", "/importacion")).andExpect(status().isOk());
        mvc.perform(como("u.operador", "/estaciones/nuevo")).andExpect(status().isForbidden());
        mvc.perform(como("u.operador", "/inicio")).andExpect(redirectedUrl("/eventos"));
    }

    @Test
    void consultaYAnalistaSoloVen() throws Exception {
        String sismo = "/eventos/" + evento("REGISTRADO", nivel()).getId();
        for (String cuenta : new String[] {"u.consulta", "u.analista"}) {
            mvc.perform(como(cuenta, "/eventos")).andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("Nuevo sismo"))))
                    .andExpect(content().string(not(containsString("title=\"Editar registro\""))))
                    .andExpect(content().string(not(containsString("title=\"Eliminar registro\""))))
                    .andExpect(content().string(not(containsString("data-ruta=\"/importacion\""))));
            mvc.perform(como(cuenta, sismo)).andExpect(status().isOk())
                    .andExpect(content().string(not(containsString(sismo + "/editar"))));
            mvc.perform(como(cuenta, "/eventos/nuevo")).andExpect(status().isForbidden());
            mvc.perform(como(cuenta, "/importacion")).andExpect(status().isForbidden());
            mvc.perform(como(cuenta, "/dashboard")).andExpect(status().isOk());
            mvc.perform(como(cuenta, "/inicio")).andExpect(redirectedUrl("/reportes"));
        }
    }

    // ---------- Apoyo ----------

    private void permiso(String rol, Map<String, Modulo> modulos, String modulo, String clae) {
        em.persist(new RolModuloPermiso(0, roles.get(rol), modulos.get(modulo), clae.charAt(0) == 'C', clae.charAt(1) == 'L',
                clae.charAt(2) == 'A', clae.charAt(3) == 'E', LocalDateTime.now(), "prueba", null, null));
    }

    private void cuenta(String username, String rol) {
        Usuario u = new Usuario();
        u.setNombres("Nombre"); u.setApellidos("Apellido"); u.setUsuario(username); u.setEmail(username + "@cssp.gob.pe");
        u.setPasswordHash(encoder.encode(CLAVE)); u.setRol(roles.get(rol)); u.setEstado("ACTIVO");
        u.setCreacionFecha(LocalDateTime.now()); u.setCreacionUsuario("prueba");
        usuarios.save(u);
    }

    private MockHttpServletRequestBuilder como(String cuenta, String ruta) {
        UserDetails detalle = detalles.loadUserByUsername(cuenta);
        return get(ruta).with(user(detalle));
    }

    private MockHttpServletRequestBuilder alta(String usuario, String email, String clave, String confirmacion, String rol) {
        return post("/usuarios").param("nombres", "Ana").param("apellidos", "Torres").param("email", email)
                .param("usuario", usuario).param("rolId", "" + roles.get(rol).getId())
                .param("password", clave).param("confirmacion", confirmacion);
    }

    /** MockMvc sin el administrador simulado de las demás pruebas: aquí se inicia sesión de verdad. */
    private MockMvc sesionReal() {
        return MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
    }
}
