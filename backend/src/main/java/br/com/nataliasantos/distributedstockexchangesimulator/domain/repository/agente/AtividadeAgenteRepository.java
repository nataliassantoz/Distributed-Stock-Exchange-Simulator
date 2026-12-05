package br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.agente;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.agente.AtividadeAgente;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AtividadeAgenteRepository extends JpaRepository<AtividadeAgente, Long> {
    @Query("""
            select atividade from AtividadeAgente atividade
            join fetch atividade.agente agente
            join fetch atividade.ativo
            order by atividade.id desc
            """)
    List<AtividadeAgente> buscarRecentes(Pageable pagina);

    @Query("""
            select atividade from AtividadeAgente atividade
            join fetch atividade.agente agente
            join fetch atividade.ativo
            where agente.id = :agenteId
            order by atividade.id desc
            """)
    List<AtividadeAgente> buscarDoAgente(@Param("agenteId") Long agenteId, Pageable pagina);

    long countByAgenteId(Long agenteId);

    Optional<AtividadeAgente> findFirstByAgenteIdOrderByIdDesc(Long agenteId);
}
