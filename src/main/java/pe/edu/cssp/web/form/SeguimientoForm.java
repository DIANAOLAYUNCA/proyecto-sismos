package pe.edu.cssp.web.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class SeguimientoForm {
    @NotNull(message = "Seleccione el sismo.")
    private Integer eventoId;
    @NotNull(message = "Seleccione un responsable.")
    private Integer responsableId;
    @NotBlank(message = "El estado es obligatorio.")
    @Pattern(regexp = "REGISTRADO|EN_EVALUACION|EN_SEGUIMIENTO|CERRADO", message = "Estado inválido.")
    private String estado = "EN_SEGUIMIENTO";
    @NotBlank(message = "Las observaciones son obligatorias.")
    @Size(max = 2000, message = "Las observaciones deben tener como máximo 2000 caracteres.")
    private String observaciones;
    @Size(max = 2000, message = "Las acciones deben tener como máximo 2000 caracteres.")
    private String acciones;

    public Integer getEventoId() { return eventoId; }
    public void setEventoId(Integer eventoId) { this.eventoId = eventoId; }
    public Integer getResponsableId() { return responsableId; }
    public void setResponsableId(Integer responsableId) { this.responsableId = responsableId; }
    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    public String getObservaciones() { return observaciones; }
    public void setObservaciones(String observaciones) { this.observaciones = observaciones; }
    public String getAcciones() { return acciones; }
    public void setAcciones(String acciones) { this.acciones = acciones; }
}
