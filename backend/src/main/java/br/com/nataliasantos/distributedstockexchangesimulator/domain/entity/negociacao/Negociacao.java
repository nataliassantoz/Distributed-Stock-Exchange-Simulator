package br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.negociacao;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ordem.Ordem;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

@Getter
@Entity
@Table(name = "negociacao")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Negociacao {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ordem_compra_id", nullable = false, updatable = false)
    private Ordem ordemCompra;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ordem_venda_id", nullable = false, updatable = false)
    private Ordem ordemVenda;

    @Column(nullable = false, updatable = false)
    private int quantidade;

    @Column(name = "preco_execucao", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal precoExecucao;

    @Column(name = "executada_em", nullable = false, updatable = false)
    private Instant executadaEm;

    public Negociacao(Ordem ordemCompra, Ordem ordemVenda, int quantidade, BigDecimal precoExecucao) {
        if (ordemCompra.getTipo() != TipoOrdem.COMPRA || ordemVenda.getTipo() != TipoOrdem.VENDA) {
            throw new IllegalArgumentException("A negociação exige uma ordem de compra e uma de venda");
        }
        if (!ordemCompra.getAtivo().getId().equals(ordemVenda.getAtivo().getId())
                || ordemCompra.getInvestidor().getId().equals(ordemVenda.getInvestidor().getId())) {
            throw new IllegalArgumentException("As ordens devem ser do mesmo ativo e de investidores distintos");
        }
        if (quantidade <= 0 || precoExecucao.signum() <= 0) {
            throw new IllegalArgumentException("Quantidade e preço da negociação devem ser positivos");
        }

        this.ordemCompra = ordemCompra;
        this.ordemVenda = ordemVenda;
        this.quantidade = quantidade;
        this.precoExecucao = precoExecucao;
        this.executadaEm = Instant.now();
    }
}
