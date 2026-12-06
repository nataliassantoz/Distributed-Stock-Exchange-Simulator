package br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.conexao;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.MotivoDesconexao;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.conexao.ConexaoCliente;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ConexaoClienteRepository extends JpaRepository<ConexaoCliente, Long> {
    Optional<ConexaoCliente> findByConexaoId(String conexaoId);

    @Query("""
            select conexao from ConexaoCliente conexao
            where conexao.investidor.id = :investidorId
            order by conexao.id desc
            """)
    List<ConexaoCliente> buscarDoInvestidor(@Param("investidorId") Long investidorId, Pageable pagina);

    @Query("""
            select conexao from ConexaoCliente conexao
            where conexao.investidor.id = :investidorId and conexao.sessaoId = :sessaoId
            and conexao.desconectadaEm is not null
            order by conexao.desconectadaEm desc, conexao.id desc
            """)
    List<ConexaoCliente> buscarDesconexoesDaSessao(@Param("investidorId") Long investidorId,
                                                   @Param("sessaoId") String sessaoId, Pageable pagina);

    @Modifying
    @Query("""
            update ConexaoCliente conexao
            set conexao.desconectadaEm = :agora, conexao.motivo = :motivo
            where conexao.desconectadaEm is null and conexao.conectadaEm < :antes
            """)
    int encerrarAbertas(@Param("antes") Instant antes, @Param("agora") Instant agora,
                        @Param("motivo") MotivoDesconexao motivo);
}
