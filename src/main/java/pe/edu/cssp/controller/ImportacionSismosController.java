package pe.edu.cssp.controller;

import java.io.IOException;
import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pe.edu.cssp.config.HilosConfig;
import pe.edu.cssp.service.ImportacionSismosService;
import pe.edu.cssp.service.importacion.ProgresoImportacion;
import pe.edu.cssp.web.error.ReglaNegocioException;

/**
 * Importación del histórico de sismos en segundo plano. La petición solo lanza el trabajo y redirige
 * a la página de progreso; esa página consulta {@code /estado} cada medio segundo para mover la barra.
 */
@Controller
@RequestMapping("/importacion/sismos")
public class ImportacionSismosController {
    private final ImportacionSismosService service;

    public ImportacionSismosController(ImportacionSismosService service) { this.service = service; }

    @GetMapping
    public String index(@RequestParam(required = false) Integer id, Model model) {
        model.addAttribute("columnas", String.join(", ", ImportacionSismosService.COLUMNAS));
        model.addAttribute("archivoEjemplo", ImportacionSismosService.ARCHIVO_EJEMPLO);
        model.addAttribute("hilos", HilosConfig.HILOS);
        model.addAttribute("recientes", service.recientes());
        if (id != null) service.progreso(id).ifPresent(p -> model.addAttribute("progreso", p));
        return "importacion/sismos";
    }

    @PostMapping
    public String importar(@RequestParam("archivo") MultipartFile archivo, Principal usuario, RedirectAttributes redirect) {
        String nombre = archivo.getOriginalFilename() == null ? "" : archivo.getOriginalFilename();
        if (archivo.isEmpty()) return error(redirect, "Seleccione un archivo CSV con el histórico de sismos.");
        if (!nombre.toLowerCase(Locale.ROOT).endsWith(".csv")) {
            return error(redirect, "Solo se aceptan archivos con extensión .csv (recibido: " + nombre + ").");
        }
        try {
            return lanzado(service.iniciar(nombre, archivo.getBytes(), usuario.getName()));
        } catch (ReglaNegocioException ex) {
            return error(redirect, ex.getMessage());
        } catch (IOException ex) {
            return error(redirect, "No se pudo leer el archivo.");
        }
    }

    @PostMapping("/ejemplo")
    public String importarEjemplo(Principal usuario, RedirectAttributes redirect) {
        try {
            return lanzado(service.iniciarEjemplo(usuario.getName()));
        } catch (ReglaNegocioException ex) {
            return error(redirect, ex.getMessage());
        }
    }

    /** Lo consulta la barra de progreso. Responde al instante: solo lee los contadores del hilo. */
    @GetMapping("/{id}/estado")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> estado(@PathVariable int id) {
        return service.progreso(id).map(p -> {
            Map<String, Object> json = new LinkedHashMap<>();
            json.put("id", p.getId());
            json.put("archivo", p.getArchivo());
            json.put("estado", p.getEstado().name());
            json.put("hilo", p.getHilo());
            json.put("total", p.getTotal());
            json.put("procesadas", p.getProcesadas());
            json.put("importadas", p.getImportadas());
            json.put("omitidas", p.getOmitidas());
            json.put("rechazadas", p.getRechazadas());
            json.put("porcentaje", p.getPorcentaje());
            json.put("segundos", p.getSegundos());
            json.put("terminado", p.isTerminado());
            json.put("errores", p.getErrores());
            return ResponseEntity.ok(json);
        }).orElse(ResponseEntity.notFound().build());
    }

    private String lanzado(ProgresoImportacion progreso) {
        return "redirect:/importacion/sismos?id=" + progreso.getId();
    }

    private String error(RedirectAttributes redirect, String mensaje) {
        redirect.addFlashAttribute("error", mensaje);
        return "redirect:/importacion/sismos";
    }
}
