package br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.negociacao;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.negociacao.Negociacao;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NegociacaoRepository extends JpaRepository<Negociacao, Long> {
}
