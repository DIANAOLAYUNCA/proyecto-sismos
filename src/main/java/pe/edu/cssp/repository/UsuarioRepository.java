package pe.edu.cssp.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pe.edu.cssp.entity.Usuario;

import java.util.Optional;

public interface UsuarioRepository extends JpaRepository<Usuario, Integer> {
    Optional<Usuario> findByUsuarioAndEstado(String usuario, String estado);

    Optional<Usuario> findByUsuarioIgnoreCase(String usuario);

    Optional<Usuario> findByEmailIgnoreCase(String email);

    long countByRol_CodigoAndEstado(String codigo, String estado);

    /** Búsqueda paginada. Cadena vacía / 0 significan "sin filtrar". */
    @Query(value = """
           select u from Usuario u
           join fetch u.rol r
           where (:texto = '' or upper(concat(u.nombres, ' ', u.apellidos)) like upper(concat('%', :texto, '%'))
                  or upper(u.usuario) like upper(concat('%', :texto, '%'))
                  or upper(u.email) like upper(concat('%', :texto, '%')))
             and (:rolId = 0 or r.id = :rolId)
             and (:estado = '' or u.estado = :estado)
           """,
           countQuery = """
           select count(u) from Usuario u
           where (:texto = '' or upper(concat(u.nombres, ' ', u.apellidos)) like upper(concat('%', :texto, '%'))
                  or upper(u.usuario) like upper(concat('%', :texto, '%'))
                  or upper(u.email) like upper(concat('%', :texto, '%')))
             and (:rolId = 0 or u.rol.id = :rolId)
             and (:estado = '' or u.estado = :estado)
           """)
    Page<Usuario> buscar(@Param("texto") String texto, @Param("rolId") int rolId,
                         @Param("estado") String estado, Pageable pageable);
}
