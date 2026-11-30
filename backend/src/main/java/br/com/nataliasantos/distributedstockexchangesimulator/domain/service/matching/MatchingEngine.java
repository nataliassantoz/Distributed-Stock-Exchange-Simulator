package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.matching;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.StatusOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ordem.Ordem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ordem.OrdemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MatchingEngine {
    private final OrdemRepository ordemRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public List<Correspondencia> buscarCorrespondencias(Ordem entrante) {
        int restante = entrante.getQuantidadeRestante();
        if (entrante.getStatus() != StatusOrdem.PENDENTE || !entrante.isReservaAtiva() || restante <= 0) {
            return List.of();
        }

        var ofertas = ordemRepository.buscarOfertas(entrante.getAtivo().getId(), StatusOrdem.PENDENTE, TipoOrdem.COMPRA);
        var correspondencias = new ArrayList<Correspondencia>();
        boolean compraEntrante = entrante.getTipo() == TipoOrdem.COMPRA;

        for (var oferta : ofertas) {
            if (oferta.getTipo() == entrante.getTipo()) {
                continue;
            }

            int comparacao = entrante.getPreco().compareTo(oferta.getPreco());
            if ((compraEntrante && comparacao < 0) || (!compraEntrante && comparacao > 0)) {
                break;
            }
            if (oferta.getSequenciaChegada() >= entrante.getSequenciaChegada()
                    || oferta.getInvestidor().getId().equals(entrante.getInvestidor().getId())) {
                continue;
            }

            int quantidade = Math.min(restante, oferta.getQuantidadeRestante());
            correspondencias.add(new Correspondencia(oferta.getId(), oferta.getPreco(), quantidade));
            restante -= quantidade;
            if (restante == 0) {
                break;
            }
        }

        return List.copyOf(correspondencias);
    }

    public record Correspondencia(Long ordemContraparteId, BigDecimal preco, int quantidade) {
    }
}
