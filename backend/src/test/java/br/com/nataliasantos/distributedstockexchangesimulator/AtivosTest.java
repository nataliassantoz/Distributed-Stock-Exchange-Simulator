package br.com.nataliasantos.distributedstockexchangesimulator;

import br.com.nataliasantos.distributedstockexchangesimulator.api.controller.ativos.AtivosController;
import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.ativo.AtivoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResultUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ativo.Ativo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.negociacao.NegociacaoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.negociacao.VolumeAtivo;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ativos.impl.AtivosServiceImpl;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AtivosTest {
    private final AtivoRepository repository = mock(AtivoRepository.class);
    private final NegociacaoRepository negociacoes = mock(NegociacaoRepository.class);
    private final AtivosController controller = new AtivosController(
            new AtivosServiceImpl(repository, negociacoes, new ApiResultUtil<>()));

    @Test
    void consultaRetornaPrecoVariacaoEVolumeSemExporCamposInternos() {
        var ativo = new Ativo("PETR4", "Petrobras", new BigDecimal("30.00"), 1000);
        ativo.setPrecoAtual(new BigDecimal("38.50"));
        when(repository.findByNomeContainingIgnoreCaseAndTickerContainingIgnoreCaseOrderByTickerAsc("", "")).thenReturn(List.of(ativo));

        var response = controller.consultar(null, null);

        assertEquals(200, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals(200, response.getBody().getCdRetorno());
        assertEquals("Operação realizada com sucesso", response.getBody().getMsgUsuario());
        assertNull(response.getBody().getMsgTecnica());
        assertEquals(List.of(new AtivoDTO.Response.Ativo(null, "PETR4", "Petrobras", new BigDecimal("38.50"),
                        new BigDecimal("28.33"), 0, new BigDecimal("0.00"), 0)),
                response.getBody().getDados());
        var json = new JsonMapper();
        assertEquals(json.readTree("""
                [{"id":null,"codigo":"PETR4","nome":"Petrobras","precoAtual":38.50,"variacaoPercentual":28.33,
                  "volumeQuantidade":0,"volumeFinanceiro":0.00,"negociacoes":0}]
                """), json.readTree(json.writeValueAsString(response.getBody().getDados())));
    }

    @Test
    void volumeSomaAsNegociacoesDoProprioAtivo() {
        var ativo = new Ativo("TEC3", "TechNova", new BigDecimal("50.00"), 1000);
        ativo.setPrecoAtual(new BigDecimal("45.00"));
        when(repository.findByNomeContainingIgnoreCaseAndTickerContainingIgnoreCaseOrderByTickerAsc("", "")).thenReturn(List.of(ativo));
        when(negociacoes.somarVolumePorAtivo()).thenReturn(List.of(
                new VolumeAtivo(null, 30L, new BigDecimal("1375.5"), 4L),
                new VolumeAtivo(99L, 500L, new BigDecimal("9999.00"), 9L)));

        var dados = controller.consultar(null, null).getBody().getDados();

        assertEquals(1, dados.size());
        assertEquals(new BigDecimal("-10.00"), dados.get(0).variacaoPercentual());
        assertEquals(30L, dados.get(0).volumeQuantidade());
        assertEquals(new BigDecimal("1375.50"), dados.get(0).volumeFinanceiro());
        assertEquals(4L, dados.get(0).negociacoes());
    }

    @Test
    void consultaSemAtivosRetornaListaVaziaComSucesso() {
        when(repository.findByNomeContainingIgnoreCaseAndTickerContainingIgnoreCaseOrderByTickerAsc("", "")).thenReturn(List.of());

        var response = controller.consultar(null, null);

        assertEquals(200, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals(200, response.getBody().getCdRetorno());
        assertEquals("Operação realizada com sucesso", response.getBody().getMsgUsuario());
        assertNull(response.getBody().getMsgTecnica());
        assertEquals(List.of(), response.getBody().getDados());
    }
}
