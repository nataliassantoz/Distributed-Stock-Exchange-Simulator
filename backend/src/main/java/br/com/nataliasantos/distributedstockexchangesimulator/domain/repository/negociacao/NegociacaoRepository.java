package br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.negociacao;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.negociacao.Negociacao;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface NegociacaoRepository extends JpaRepository<Negociacao, Long> {
    @Query("""
            select negociacao from Negociacao negociacao
            join fetch negociacao.ordemCompra compra
            join fetch compra.ativo ativo
            where ativo.id = :ativoId
            order by negociacao.id desc
            """)
    List<Negociacao> buscarRecentesDoAtivo(@Param("ativoId") Long ativoId, Pageable pagina);

    @Query("""
            select negociacao from Negociacao negociacao
            join fetch negociacao.ordemCompra compra
            join fetch negociacao.ordemVenda venda
            join fetch compra.ativo ativo
            where compra.investidor.id = :investidorId or venda.investidor.id = :investidorId
            order by negociacao.id desc
            """)
    List<Negociacao> buscarDoInvestidor(@Param("investidorId") Long investidorId, Pageable pagina);

    @Query("""
            select negociacao from Negociacao negociacao
            join fetch negociacao.ordemCompra compra
            join fetch negociacao.ordemVenda venda
            join fetch compra.ativo ativo
            where (compra.investidor.id = :investidorId or venda.investidor.id = :investidorId)
            and negociacao.executadaEm >= :desde
            order by negociacao.id
            """)
    List<Negociacao> buscarDoInvestidorDesde(@Param("investidorId") Long investidorId,
                                             @Param("desde") Instant desde, Pageable pagina);

    @Query("""
            select negociacao from Negociacao negociacao
            join fetch negociacao.ordemCompra compra
            join fetch negociacao.ordemVenda venda
            where compra.id = :ordemId or venda.id = :ordemId
            order by negociacao.id
            """)
    List<Negociacao> buscarDaOrdem(@Param("ordemId") Long ordemId);
}
