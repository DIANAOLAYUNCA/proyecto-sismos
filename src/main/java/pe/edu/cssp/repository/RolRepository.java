package pe.edu.cssp.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import pe.edu.cssp.entity.Rol;

public interface RolRepository extends JpaRepository<Rol, Integer> {
    List<Rol> findAllByOrderByIdAsc();
}
