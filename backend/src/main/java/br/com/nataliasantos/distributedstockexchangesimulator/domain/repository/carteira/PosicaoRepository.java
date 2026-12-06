package br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.carteira;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.carteira.Posicao;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PosicaoRepository extends JpaRepository<Posicao, Long> {
    @Query("""
            select posicao from Posicao posicao
            join fetch posicao.ativo ativo
            where posicao.usuario.id = :idUsuario and posicao.quantidade > 0
            order by ativo.ticker
            """)
    List<Posicao> consultarPorUsuario(@Param("idUsuario") Long idUsuario);

    @Query("select coalesce(sum(posicao.quantidade), 0) from Posicao posicao where posicao.ativo.id = :idAtivo")
    long somarQuantidadeDoAtivo(@Param("idAtivo") Long idAtivo);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Posicao> findByUsuarioIdAndAtivoId(Long idUsuario, Long idAtivo);
}
