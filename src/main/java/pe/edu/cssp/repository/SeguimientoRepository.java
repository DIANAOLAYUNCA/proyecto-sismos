package pe.edu.cssp.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pe.edu.cssp.entity.Seguimiento;

public interface SeguimientoRepository extends JpaRepository<Seguimiento, Integer> {
    List<Seguimiento> findByEvento_IdOrderByIdDesc(int eventoId);

    Optional<Seguimiento> findFirstByEvento_IdOrderByIdDesc(int eventoId);

    /** Búsqueda paginada. Cadena vacía significa "sin filtrar". */
    @Query(value = """
           select s from Seguimiento s
           join fetch s.evento e
           join fetch s.responsable u
           where (:texto = '' or upper(e.codigo) like upper(concat('%', :texto, '%'))
                  or upper(e.referencia) like upper(concat('%', :texto, '%'))
                  or upper(concat(u.nombres, ' ', u.apellidos)) like upper(concat('%', :texto, '%')))
             and (:estado = '' or s.estado = :estado)
           """,
           countQuery = """
           select count(s) from Seguimiento s
           where (:texto = '' or upper(s.evento.codigo) like upper(concat('%', :texto, '%'))
                  or upper(s.evento.referencia) like upper(concat('%', :texto, '%'))
                  or upper(concat(s.responsable.nombres, ' ', s.responsable.apellidos)) like upper(concat('%', :texto, '%')))
             and (:estado = '' or s.estado = :estado)
           """)
    Page<Seguimiento> buscar(@Param("texto") String texto, @Param("estado") String estado, Pageable pageable);
}
