package pe.edu.cssp.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import pe.edu.cssp.security.Permisos;

/** Primera pantalla tras iniciar sesión: el dashboard, o los sismos si el rol no puede verlo. */
@Controller
public class InicioController {
    private final Permisos permisos;

    public InicioController(Permisos permisos) {
        this.permisos = permisos;
    }

    @GetMapping("/inicio")
    public String inicio() {
        return permisos.puede("DASHBOARD", "LEER") ? "redirect:/reportes" : "redirect:/eventos";
    }
}
