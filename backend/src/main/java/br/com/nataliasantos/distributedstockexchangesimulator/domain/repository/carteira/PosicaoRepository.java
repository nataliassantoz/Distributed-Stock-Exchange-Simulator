package br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.carteira;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.carteira.Posicao;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PosicaoRepository extends JpaRepository<Posicao, Long> {
    @Query("""
            select posicao from Posicao posicao
            join fetch posicao.ativo ativo
            where posicao.usuario.id = :idUsuario and posicao.quantidade > 0
            order by ativo.ticker
            """)
    List<Posicao> consultarPorUsuario(@Param("idUsuario") Long idUsuario);
}
