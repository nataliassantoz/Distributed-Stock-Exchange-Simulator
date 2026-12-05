package br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.agente;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.PerfilAgente;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.usuario.Usuario;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "agente")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Agente {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false, updatable = false)
    private Usuario usuario;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private PerfilAgente perfil;

    @Column(nullable = false)
    private boolean executando;

    public Agente(Usuario usuario, PerfilAgente perfil) {
        this.usuario = usuario;
        this.perfil = perfil;
    }

    public void iniciar() {
        executando = true;
    }

    public void parar() {
        executando = false;
    }
}
