package br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ordem;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.StatusOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ordem.Ordem;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface OrdemRepository extends JpaRepository<Ordem, Long> {
    @Query("""
            select ordem.ativo.id from Ordem ordem
            where ordem.id = :id and ordem.investidor.id = :investidorId
            """)
    Optional<Long> buscarAtivoDaOrdem(@Param("id") Long id, @Param("investidorId") Long investidorId);

    @Query("""
            select ordem from Ordem ordem
            join fetch ordem.ativo
            where ordem.investidor.id = :investidorId
            order by ordem.id desc
            """)
    List<Ordem> buscarDoInvestidor(@Param("investidorId") Long investidorId, Pageable pagina);

    @Query("""
            select ordem from Ordem ordem
            join fetch ordem.ativo
            where ordem.investidor.id = :investidorId and ordem.status = :status
            order by ordem.id
            """)
    List<Ordem> buscarDoInvestidorPorStatus(@Param("investidorId") Long investidorId,
                                            @Param("status") StatusOrdem status);

    Optional<Ordem> findByInvestidorIdAndChaveIdempotencia(Long investidorId, String chaveIdempotencia);

    @Query("""
            select ordem from Ordem ordem
            where ordem.ativo.id = :ativoId
              and ordem.status = :status
              and ordem.quantidadeRestante > 0
              and ordem.reservaAtiva = true
            order by ordem.tipo,
                     case when ordem.tipo = :compra then -ordem.preco else ordem.preco end,
                     ordem.sequenciaChegada
            """)
    List<Ordem> buscarOfertas(@Param("ativoId") Long ativoId, @Param("status") StatusOrdem status,
                             @Param("compra") TipoOrdem compra);
}
