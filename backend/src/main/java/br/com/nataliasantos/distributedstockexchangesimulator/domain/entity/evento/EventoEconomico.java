package br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.evento;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoEventoEconomico;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

@Getter
@Entity
@Table(name = "evento_economico")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EventoEconomico {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ativo_id", nullable = false, updatable = false)
    private Ativo ativo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private TipoEventoEconomico tipo;

    @Column(name = "variacao_percentual", nullable = false, precision = 5, scale = 2, updatable = false)
    private BigDecimal variacaoPercentual;

    @Column(nullable = false, length = 150, updatable = false)
    private String descricao;

    @Column(name = "preco_referencia_anterior", nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal precoReferenciaAnterior;

    @Column(name = "preco_referencia", nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal precoReferencia;

    @Column(name = "disparado_em", nullable = false, updatable = false)
    private Instant disparadoEm;

    public EventoEconomico(Ativo ativo, TipoEventoEconomico tipo, BigDecimal variacaoPercentual, String descricao,
                           BigDecimal precoReferenciaAnterior, BigDecimal precoReferencia) {
        this.ativo = ativo;
        this.tipo = tipo;
        this.variacaoPercentual = variacaoPercentual;
        this.descricao = descricao;
        this.precoReferenciaAnterior = precoReferenciaAnterior;
        this.precoReferencia = precoReferencia;
        this.disparadoEm = Instant.now();
    }
}
