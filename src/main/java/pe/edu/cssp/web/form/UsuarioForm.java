package pe.edu.cssp.web.form;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import pe.edu.cssp.validation.UsuarioValido;

@UsuarioValido
public class UsuarioForm {
    private Integer id;
    @NotBlank(message = "Los nombres son obligatorios.")
    @Size(max = 100, message = "Los nombres deben tener como máximo 100 caracteres.")
    private String nombres;
    @NotBlank(message = "Los apellidos son obligatorios.")
    @Size(max = 100, message = "Los apellidos deben tener como máximo 100 caracteres.")
    private String apellidos;
    @NotBlank(message = "El correo es obligatorio.")
    @Email(message = "El correo no tiene un formato válido.")
    @Size(max = 150, message = "El correo debe tener como máximo 150 caracteres.")
    private String email;
    @NotBlank(message = "El nombre de usuario es obligatorio.")
    @Pattern(regexp = "[A-Za-z0-9._-]{4,50}", message = "Use de 4 a 50 letras, números, punto, guion o guion bajo.")
    private String usuario;
    @NotNull(message = "Seleccione el rol.")
    private Integer rolId;
    /** Obligatoria al registrar; al editar, vacía significa "no cambiarla". */
    private String password;
    private String confirmacion;

    public Integer getId() { return id; } public void setId(Integer id) { this.id = id; }
    public String getNombres() { return nombres; } public void setNombres(String nombres) { this.nombres = nombres; }
    public String getApellidos() { return apellidos; } public void setApellidos(String apellidos) { this.apellidos = apellidos; }
    public String getEmail() { return email; } public void setEmail(String email) { this.email = email; }
    public String getUsuario() { return usuario; } public void setUsuario(String usuario) { this.usuario = usuario; }
    public Integer getRolId() { return rolId; } public void setRolId(Integer rolId) { this.rolId = rolId; }
    public String getPassword() { return password; } public void setPassword(String password) { this.password = password; }
    public String getConfirmacion() { return confirmacion; } public void setConfirmacion(String confirmacion) { this.confirmacion = confirmacion; }
}
