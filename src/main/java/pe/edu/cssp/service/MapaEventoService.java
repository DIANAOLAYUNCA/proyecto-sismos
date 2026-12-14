package pe.edu.cssp.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import pe.edu.cssp.entity.Evento;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

@Service
public class MapaEventoService {
    private final String apiKey;

    public MapaEventoService(@Value("${erp.integraciones.google-maps-api-key:}") String apiKey) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
    }

    public Optional<String> urlEmbed(Evento evento) {
        if (apiKey.isBlank()) return Optional.empty();
        String consulta = URLEncoder.encode(ubicacion(evento), StandardCharsets.UTF_8);
        String clave = URLEncoder.encode(apiKey, StandardCharsets.UTF_8);
        return Optional.of("https://www.google.com/maps/embed/v1/place?key=" + clave + "&q=" + consulta);
    }

    public String urlBusqueda(Evento evento) {
        return "https://www.google.com/maps/search/?api=1&query="
                + URLEncoder.encode(ubicacion(evento), StandardCharsets.UTF_8);
    }
    
    private String ubicacion(Evento evento) {
        return String.join(", ", evento.getReferencia(), evento.getUbicacion().getNombre(), "Perú");
    }
}
