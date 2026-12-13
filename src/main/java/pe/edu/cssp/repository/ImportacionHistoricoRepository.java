package pe.edu.cssp.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import pe.edu.cssp.entity.ImportacionHistorico;

public interface ImportacionHistoricoRepository extends JpaRepository<ImportacionHistorico, Integer> {
    List<ImportacionHistorico> findTop10ByOrderByIdDesc();
}
