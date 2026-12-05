package br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.agente;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.AcaoAgente;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.ResultadoAtividade;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

@Getter
@Entity
@Table(name = "atividade_agente")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AtividadeAgente {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "agente_id", nullable = false, updatable = false)
    private Agente agente;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ativo_id", nullable = false, updatable = false)
    private Ativo ativo;

    @Column(name = "ordem_id", updatable = false)
    private Long ordemId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12, updatable = false)
    private AcaoAgente acao;

    @Column(updatable = false)
    private Integer quantidade;

    @Column(precision = 19, scale = 2, updatable = false)
    private BigDecimal preco;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private ResultadoAtividade resultado;

    @Column(nullable = false, length = 255, updatable = false)
    private String motivo;

    @Column(name = "criada_em", nullable = false, updatable = false)
    private Instant criadaEm;

    public AtividadeAgente(Agente agente, Ativo ativo, Long ordemId, AcaoAgente acao, Integer quantidade,
                           BigDecimal preco, ResultadoAtividade resultado, String motivo) {
        this.agente = agente;
        this.ativo = ativo;
        this.ordemId = ordemId;
        this.acao = acao;
        this.quantidade = quantidade;
        this.preco = preco;
        this.resultado = resultado;
        this.motivo = motivo.length() > 255 ? motivo.substring(0, 255) : motivo;
        this.criadaEm = Instant.now();
    }
}
