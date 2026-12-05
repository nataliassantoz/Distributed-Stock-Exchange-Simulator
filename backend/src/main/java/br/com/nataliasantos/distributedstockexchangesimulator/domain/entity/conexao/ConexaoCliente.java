package br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.conexao;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.MotivoDesconexao;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.usuario.Usuario;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.Instant;

@Getter
@Entity
@Table(name = "conexao_cliente")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConexaoCliente {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false, updatable = false)
    private Usuario investidor;

    @Column(name = "sessao_id", length = 100, updatable = false)
    private String sessaoId;

    @Column(name = "conexao_id", nullable = false, length = 100, updatable = false)
    private String conexaoId;

    @Column(name = "conectada_em", nullable = false, updatable = false)
    private Instant conectadaEm;

    @Column(name = "desconectada_em")
    private Instant desconectadaEm;

    @Enumerated(EnumType.STRING)
    @Column(length = 25)
    private MotivoDesconexao motivo;

    @Column(name = "codigo_fechamento")
    private Integer codigoFechamento;

    public ConexaoCliente(Usuario investidor, String sessaoId, String conexaoId) {
        this.investidor = investidor;
        this.sessaoId = sessaoId;
        this.conexaoId = conexaoId;
        this.conectadaEm = Instant.now();
    }

    public boolean isAtiva() {
        return desconectadaEm == null;
    }

    public void encerrar(MotivoDesconexao motivo, Integer codigoFechamento) {
        if (!isAtiva()) {
            return;
        }
        this.desconectadaEm = Instant.now();
        this.motivo = motivo;
        this.codigoFechamento = codigoFechamento;
    }

    public Duration duracao() {
        return Duration.between(conectadaEm, desconectadaEm == null ? Instant.now() : desconectadaEm);
    }
}
