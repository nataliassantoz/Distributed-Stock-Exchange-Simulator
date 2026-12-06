package br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AtivoRepository extends JpaRepository<Ativo, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select ativo from Ativo ativo where ativo.id = :id")
    Optional<Ativo> buscarParaAtualizacao(@Param("id") Long id);

    List<Ativo> findByNomeContainingIgnoreCaseAndTickerContainingIgnoreCaseOrderByTickerAsc(
            String nome, String ticker);
}
