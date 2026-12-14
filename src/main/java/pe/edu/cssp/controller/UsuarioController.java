package pe.edu.cssp.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pe.edu.cssp.entity.Rol;
import pe.edu.cssp.entity.RolModuloPermiso;
import pe.edu.cssp.entity.Usuario;
import pe.edu.cssp.service.UsuarioService;
import pe.edu.cssp.web.error.ReglaNegocioException;
import pe.edu.cssp.web.form.UsuarioForm;
import pe.edu.cssp.web.paginacion.PaginaVista;
import pe.edu.cssp.web.paginacion.Paginacion;

@Controller
@RequestMapping("/usuarios")
public class UsuarioController {
    /** Columna pública -> propiedades de la consulta (r = rol). */
    private static final Map<String, String> ORDEN = Map.of(
            "id", "id",
            "usuario", "usuario,id",
            "nombre", "apellidos,nombres,id",
            "email", "email,id",
            "rol", "r.nombre,id",
            "estado", "estado,id");

    private final UsuarioService usuarioService;

    public UsuarioController(UsuarioService usuarioService) { this.usuarioService = usuarioService; }

    @GetMapping
    public String listar(@RequestParam(name = "q", required = false) String texto,
                         @RequestParam(required = false) Integer rolId,
                         @RequestParam(required = false) String estado,
                         @RequestParam(required = false) Integer pagina,
                         @RequestParam(required = false) Integer tamano,
                         @RequestParam(required = false) String orden,
                         @RequestParam(required = false) String dir,
                         HttpServletRequest request, Model model) {
        Paginacion.Pedido pedido = Paginacion.pedido(pagina, tamano, orden, dir, ORDEN, "id");
        model.addAttribute("pagina", new PaginaVista<>(usuarioService.buscar(texto, rolId, estado, pedido.pageable()), pedido, request));
        model.addAttribute("roles", usuarioService.roles());
        model.addAttribute("textoBuscado", texto);
        model.addAttribute("rolSeleccionado", rolId);
        model.addAttribute("estadoSeleccionado", estado);
        return "usuarios/lista";
    }

    /** Qué puede hacer cada rol, leído de la tabla Rol_Modulo_Permiso. */
    @GetMapping("/roles")
    public String roles(Model model) {
        Map<Rol, List<RolModuloPermiso>> permisos = new LinkedHashMap<>();
        usuarioService.roles().forEach(r -> permisos.put(r, usuarioService.permisosDe(r.getId())));
        model.addAttribute("permisosPorRol", permisos);
        return "usuarios/roles";
    }

    @GetMapping("/{id}")
    public String detalle(@PathVariable int id, Model model) {
        model.addAttribute("cuenta", usuarioService.buscarPorId(id));
        return "usuarios/detalle";
    }

    @GetMapping("/nuevo")
    public String nuevo(Model model) {
        cargarFormulario(model, new UsuarioForm(), null);
        return "usuarios/formulario";
    }

    @PostMapping
    public String registrar(@Valid @ModelAttribute UsuarioForm usuarioForm, BindingResult binding, Principal actor,
                            Model model, RedirectAttributes redirect) {
        // Un alta nunca lleva id: si llegara, la validación de repetidos lo tomaría como edición.
        if (usuarioForm.getId() != null) throw new ReglaNegocioException("El registro de un usuario no debe llevar identificador.");
        if (binding.hasErrors()) { cargarFormulario(model, usuarioForm, null); return "usuarios/formulario"; }
        try {
            Usuario creado = usuarioService.registrar(usuarioForm, actor.getName());
            redirect.addFlashAttribute("exito", "Usuario registrado correctamente.");
            return "redirect:/usuarios/" + creado.getId();
        } catch (ReglaNegocioException error) {
            cargarFormulario(model, usuarioForm, null);
            model.addAttribute("error", error.getMessage());
            return "usuarios/formulario";
        }
    }

    @GetMapping("/{id}/editar")
    public String editar(@PathVariable int id, Model model) {
        Usuario u = usuarioService.buscarPorId(id);
        UsuarioForm form = new UsuarioForm();
        form.setId(id);
        form.setNombres(u.getNombres());
        form.setApellidos(u.getApellidos());
        form.setEmail(u.getEmail());
        form.setUsuario(u.getUsuario());
        form.setRolId(u.getRol().getId());
        cargarFormulario(model, form, id);
        return "usuarios/formulario";
    }

    @PostMapping("/{id}/editar")
    public String actualizar(@PathVariable int id, @Valid @ModelAttribute UsuarioForm usuarioForm, BindingResult binding,
                             Principal actor, Model model, RedirectAttributes redirect) {
        // La validación de repetidos usa el id del formulario: debe ser el de la URL.
        if (usuarioForm.getId() == null || usuarioForm.getId() != id) throw new ReglaNegocioException("El usuario a editar no coincide.");
        if (binding.hasErrors()) { cargarFormulario(model, usuarioForm, id); return "usuarios/formulario"; }
        try {
            usuarioService.actualizar(id, usuarioForm, actor.getName());
            redirect.addFlashAttribute("exito", "Usuario actualizado correctamente.");
            return "redirect:/usuarios/" + id;
        } catch (ReglaNegocioException error) {
            cargarFormulario(model, usuarioForm, id);
            model.addAttribute("error", error.getMessage());
            return "usuarios/formulario";
        }
    }

    /** Pantalla de confirmación para activar o desactivar. */
    @GetMapping("/{id}/estado")
    public String confirmarEstado(@PathVariable int id, Model model) {
        model.addAttribute("cuenta", usuarioService.buscarPorId(id));
        return "usuarios/estado";
    }

    @PostMapping("/{id}/estado")
    public String cambiarEstado(@PathVariable int id, @RequestParam boolean activar, Principal actor,
                                RedirectAttributes redirect) {
        try {
            usuarioService.cambiarEstado(id, activar, actor.getName());
            redirect.addFlashAttribute("exito", activar ? "Cuenta activada." : "Cuenta desactivada.");
        } catch (ReglaNegocioException error) {
            redirect.addFlashAttribute("error", error.getMessage());
        }
        return "redirect:/usuarios";
    }

    private void cargarFormulario(Model model, UsuarioForm form, Integer id) {
        form.setPassword(null);
        form.setConfirmacion(null);
        model.addAttribute("usuarioForm", form);
        model.addAttribute("usuarioId", id);
        model.addAttribute("roles", usuarioService.roles());
    }
}
