package br.com.nataliasantos.distributedstockexchangesimulator;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.StatusOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ordem.Ordem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.usuario.Usuario;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ordem.OrdemRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.matching.MatchingEngine;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MatchingEngineTest {
    private final OrdemRepository repository = mock(OrdemRepository.class);
    private final MatchingEngine matchingEngine = new MatchingEngine(repository);

    @Test
    void compraPulaOfertaPropriaEConsomeContrapartesEmOrdemDePrioridade() {
        var entrante = ordem(10, 1, TipoOrdem.COMPRA, 5, "100.00");
        var ofertas = List.of(
                entrante,
                ordem(1, 1, TipoOrdem.VENDA, 5, "95.00"),
                ordem(2, 2, TipoOrdem.VENDA, 2, "96.00"),
                ordem(3, 3, TipoOrdem.VENDA, 4, "96.00"));
        when(repository.buscarOfertas(1L, StatusOrdem.PENDENTE, TipoOrdem.COMPRA)).thenReturn(ofertas);

        assertEquals(List.of(
                new MatchingEngine.Correspondencia(2L, new BigDecimal("96.00"), 2),
                new MatchingEngine.Correspondencia(3L, new BigDecimal("96.00"), 3)),
                matchingEngine.buscarCorrespondencias(entrante));
        assertEquals(5, entrante.getQuantidadeRestante());
    }

    @Test
    void vendaAceitaPrecoIgualEParaQuandoOPrecoFicaAbaixoDoLimite() {
        var entrante = ordem(10, 1, TipoOrdem.VENDA, 5, "100.00");
        var ofertas = List.of(
                ordem(11, 2, TipoOrdem.COMPRA, 5, "101.00"),
                ordem(2, 2, TipoOrdem.COMPRA, 2, "100.00"),
                ordem(3, 3, TipoOrdem.COMPRA, 5, "99.00"));
        when(repository.buscarOfertas(1L, StatusOrdem.PENDENTE, TipoOrdem.COMPRA)).thenReturn(ofertas);

        assertEquals(List.of(new MatchingEngine.Correspondencia(2L, new BigDecimal("100.00"), 2)),
                matchingEngine.buscarCorrespondencias(entrante));
    }

    private Ordem ordem(long id, long investidorId, TipoOrdem tipo, int quantidade, String preco) {
        var ativo = mock(Ativo.class);
        when(ativo.getId()).thenReturn(1L);
        var investidor = mock(Usuario.class);
        when(investidor.getId()).thenReturn(investidorId);
        var ordem = new Ordem(investidor, ativo, tipo, quantidade, new BigDecimal(preco), id);
        ReflectionTestUtils.setField(ordem, "id", id);
        ordem.ativarReserva();
        return ordem;
    }
}
