package br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.carteira;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.usuario.Usuario;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "posicao", uniqueConstraints = @UniqueConstraint(
        name = "uk_posicao_usuario_ativo", columnNames = {"usuario_id", "ativo_id"}))
public class Posicao {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ativo_id", nullable = false)
    private Ativo ativo;

    @Column(nullable = false)
    private Integer quantidade;

    @Column(name = "quantidade_reservada", nullable = false)
    private int quantidadeReservada;

    @Column(name = "preco_medio", precision = 19, scale = 4)
    private BigDecimal precoMedio;

    public Posicao(Usuario usuario, Ativo ativo) {
        this.usuario = usuario;
        this.ativo = ativo;
        this.quantidade = 0;
    }

    public void creditar(int unidades, BigDecimal preco) {
        var custoAnterior = custoBase().multiply(BigDecimal.valueOf(quantidade));
        var custoNovo = preco.multiply(BigDecimal.valueOf(unidades));
        quantidade = Math.addExact(quantidade, unidades);
        precoMedio = custoAnterior.add(custoNovo).divide(BigDecimal.valueOf(quantidade), 4, RoundingMode.HALF_UP);
    }

    private BigDecimal custoBase() {
        if (precoMedio != null) {
            return precoMedio;
        }
        return quantidade > 0 ? ativo.getPrecoInicial() : BigDecimal.ZERO;
    }

    public void consumirReserva(int unidades) {
        if (unidades <= 0 || unidades > quantidadeReservada) {
            throw new IllegalStateException("Quantidade reservada insuficiente para a negociação");
        }
        liberarReserva(unidades);
        quantidade -= unidades;
        if (quantidade == 0) {
            precoMedio = null;
        }
    }

    public int getQuantidadeDisponivel() {
        return quantidade - quantidadeReservada;
    }

    public void liberarReserva(int unidades) {
        quantidadeReservada -= unidades;
    }

    public void reservar(int unidades) {
        quantidadeReservada += unidades;
    }
}
