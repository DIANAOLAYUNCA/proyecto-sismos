package pe.edu.cssp.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import pe.edu.cssp.entity.Estacion;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

@Service
public class MapaEstacionService {
    private final String apiKey;

    public MapaEstacionService(@Value("${erp.integraciones.google-maps-api-key:}") String apiKey) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
    }

    public Optional<String> urlEmbed(Estacion estacion) {
        if (apiKey.isBlank()) return Optional.empty();
        String consulta = URLEncoder.encode(ubicacion(estacion), StandardCharsets.UTF_8);
        String clave = URLEncoder.encode(apiKey, StandardCharsets.UTF_8);
        return Optional.of("https://www.google.com/maps/embed/v1/place?key=" + clave + "&q=" + consulta);
    }

    public String urlBusqueda(Estacion estacion) {
        return "https://www.google.com/maps/search/?api=1&query="
                + URLEncoder.encode(ubicacion(estacion), StandardCharsets.UTF_8);
    }

    private String ubicacion(Estacion estacion) {
        if (estacion.getDireccion() == null || estacion.getDireccion().isBlank()) {
            return String.join(",", estacion.getLatitud().toPlainString(), estacion.getLongitud().toPlainString());
        }
        return String.join(", ", estacion.getDireccion(), estacion.getUbicacion().getNombre(), "Perú");
    }
}
