package br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.carteira;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.usuario.Usuario;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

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

    public Posicao(Usuario usuario, Ativo ativo) {
        this.usuario = usuario;
        this.ativo = ativo;
        this.quantidade = 0;
    }

    public void creditar(int unidades) {
        quantidade = Math.addExact(quantidade, unidades);
    }

    public void consumirReserva(int unidades) {
        if (unidades <= 0 || unidades > quantidadeReservada) {
            throw new IllegalStateException("Quantidade reservada insuficiente para a negociação");
        }
        liberarReserva(unidades);
        quantidade -= unidades;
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
