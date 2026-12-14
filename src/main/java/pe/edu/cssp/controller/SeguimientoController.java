package pe.edu.cssp.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.Map;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pe.edu.cssp.entity.Seguimiento;
import pe.edu.cssp.service.SeguimientoService;
import pe.edu.cssp.web.error.ReglaNegocioException;
import pe.edu.cssp.web.form.SeguimientoForm;
import pe.edu.cssp.web.paginacion.PaginaVista;
import pe.edu.cssp.web.paginacion.Paginacion;

@Controller
@RequestMapping("/seguimientos")
public class SeguimientoController {
    /** Columna pública -> propiedades de la consulta (e = sismo, u = responsable). */
    private static final Map<String, String> ORDEN = Map.of(
            "id", "id",
            "sismo", "e.codigo,id",
            "responsable", "u.apellidos,u.nombres,id",
            "estado", "estado,id",
            "fecha", "creacionFecha,id");

    private final SeguimientoService seguimientoService;

    public SeguimientoController(SeguimientoService seguimientoService) { this.seguimientoService = seguimientoService; }

    @GetMapping
    public String listar(@RequestParam(name = "q", required = false) String texto,
                         @RequestParam(required = false) String estado,
                         @RequestParam(required = false) Integer pagina,
                         @RequestParam(required = false) Integer tamano,
                         @RequestParam(required = false) String orden,
                         @RequestParam(required = false) String dir,
                         HttpServletRequest request, Model model) {
        Paginacion.Pedido pedido = Paginacion.pedido(pagina, tamano, orden, dir, ORDEN, "fecha", "desc");
        model.addAttribute("pagina", new PaginaVista<>(seguimientoService.buscar(texto, estado, pedido.pageable()), pedido, request));
        model.addAttribute("textoBuscado", texto);
        model.addAttribute("estadoSeleccionado", estado);
        return "seguimientos/lista";
    }

    @GetMapping("/{id}")
    public String detalle(@PathVariable int id, Model model) {
        model.addAttribute("seguimiento", seguimientoService.buscarPorId(id));
        return "seguimientos/detalle";
    }

    @GetMapping("/nuevo")
    public String nuevo(@RequestParam(required = false) Integer eventoId, Principal actor, Model model) {
        SeguimientoForm form = new SeguimientoForm();
        form.setEventoId(eventoId);
        seguimientoService.responsables().stream()
                .filter(u -> u.getUsuario().equals(actor.getName()))
                .findFirst()
                .ifPresent(u -> form.setResponsableId(u.getId()));
        cargarFormulario(model, form, null);
        return "seguimientos/formulario";
    }

    @PostMapping
    public String registrar(@Valid @ModelAttribute SeguimientoForm seguimientoForm, BindingResult binding, Principal actor,
                            Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) { cargarFormulario(model, seguimientoForm, null); return "seguimientos/formulario"; }
        try {
            Seguimiento creado = seguimientoService.registrar(seguimientoForm, actor.getName());
            redirect.addFlashAttribute("exito", "Seguimiento registrado correctamente.");
            return "redirect:/seguimientos/" + creado.getId();
        } catch (ReglaNegocioException error) {
            cargarFormulario(model, seguimientoForm, null);
            model.addAttribute("error", error.getMessage());
            return "seguimientos/formulario";
        }
    }

    @GetMapping("/{id}/editar")
    public String editar(@PathVariable int id, Model model) {
        Seguimiento s = seguimientoService.buscarPorId(id);
        SeguimientoForm form = new SeguimientoForm();
        form.setEventoId(s.getEvento().getId());
        form.setResponsableId(s.getResponsable().getId());
        form.setEstado(s.getEstado());
        form.setObservaciones(s.getObservaciones());
        form.setAcciones(s.getAcciones());
        cargarFormulario(model, form, id);
        return "seguimientos/formulario";
    }

    @PostMapping("/{id}/editar")
    public String actualizar(@PathVariable int id, @Valid @ModelAttribute SeguimientoForm seguimientoForm, BindingResult binding,
                             Principal actor, Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) { cargarFormulario(model, seguimientoForm, id); return "seguimientos/formulario"; }
        try {
            seguimientoService.actualizar(id, seguimientoForm, actor.getName());
            redirect.addFlashAttribute("exito", "Seguimiento actualizado correctamente.");
            return "redirect:/seguimientos/" + id;
        } catch (ReglaNegocioException error) {
            cargarFormulario(model, seguimientoForm, id);
            model.addAttribute("error", error.getMessage());
            return "seguimientos/formulario";
        }
    }

    private void cargarFormulario(Model model, SeguimientoForm form, Integer id) {
        model.addAttribute("seguimientoForm", form);
        model.addAttribute("seguimientoId", id);
        model.addAttribute("responsables", seguimientoService.responsables());
        if (id == null) {
            model.addAttribute("eventos", seguimientoService.eventosAbiertos());
        } else {
            Seguimiento actual = seguimientoService.buscarPorId(id);
            model.addAttribute("actual", actual);
        }
    }
}
