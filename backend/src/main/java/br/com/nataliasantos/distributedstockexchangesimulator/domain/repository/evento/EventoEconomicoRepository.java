package br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.evento;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.evento.EventoEconomico;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface EventoEconomicoRepository extends JpaRepository<EventoEconomico, Long> {
    @Query("select evento from EventoEconomico evento join fetch evento.ativo order by evento.id desc")
    List<EventoEconomico> buscarRecentes(Pageable pagina);
}
