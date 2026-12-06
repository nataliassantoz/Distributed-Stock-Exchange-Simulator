package br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.agente;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.PerfilAgente;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.agente.Agente;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface AgenteRepository extends JpaRepository<Agente, Long> {
    Optional<Agente> findByPerfil(PerfilAgente perfil);

    List<Agente> findByExecutandoTrue();

    @Query("select agente from Agente agente join fetch agente.usuario order by agente.id")
    List<Agente> listarComUsuario();
}
