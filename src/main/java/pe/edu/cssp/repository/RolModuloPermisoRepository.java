package pe.edu.cssp.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import pe.edu.cssp.entity.RolModuloPermiso;

public interface RolModuloPermisoRepository extends JpaRepository<RolModuloPermiso, Integer> {
    List<RolModuloPermiso> findByRol_Id(int rolId);
}
