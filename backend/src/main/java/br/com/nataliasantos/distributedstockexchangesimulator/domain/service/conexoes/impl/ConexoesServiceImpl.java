package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.conexoes.impl;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.conexao.ConexaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.negociacao.NegociacaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResultUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.MotivoDesconexao;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.StatusOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.conexao.ConexaoCliente;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.carteira.PosicaoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.conexao.ConexaoClienteRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.negociacao.NegociacaoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ordem.OrdemRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.usuario.UsuarioRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.conexoes.ConexoesService;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.conexoes.utils.ConexoesUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.investidores.utils.InvestidoresUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.negociacoes.utils.NegociacoesUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ordens.utils.OrdensUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ConexoesServiceImpl implements ConexoesService {
    private static final int LIMITE_HISTORICO = 20;
    private static final int LIMITE_NEGOCIACOES = 100;

    private final ConexaoClienteRepository conexaoRepository;
    private final UsuarioRepository usuarioRepository;
    private final PosicaoRepository posicaoRepository;
    private final OrdemRepository ordemRepository;
    private final NegociacaoRepository negociacaoRepository;
    private final ApiResultUtil<List<ConexaoDTO.Response.Conexao>> listaResult;
    private final ApiResultUtil<ConexaoDTO.Response.Recuperacao> recuperacaoResult;
    private final Instant inicializadoEm = Instant.now();

    @Override
    @Transactional
    public void registrarAbertura(Long investidorId, String sessaoId, String conexaoId) {
        var conexao = conexaoRepository.save(new ConexaoCliente(usuarioRepository.getReferenceById(investidorId),
                sessaoId, conexaoId));
        log.info("Investidor {} conectado ao tempo real (conexão {})", investidorId, conexao.getId());
    }

    @Override
    @Transactional
    public void registrarEncerramento(String conexaoId, MotivoDesconexao motivo, Integer codigoFechamento) {
        conexaoRepository.findByConexaoId(conexaoId).filter(ConexaoCliente::isAtiva).ifPresent(conexao -> {
            conexao.encerrar(motivo, codigoFechamento);
            if (motivo == MotivoDesconexao.ENCERRADA_PELO_CLIENTE) {
                log.info("Investidor {} encerrou a conexão {} após {} s", conexao.getInvestidor().getId(),
                        conexao.getId(), conexao.duracao().toSeconds());
            } else {
                log.warn("Desconexão detectada: investidor {}, conexão {}, motivo {}, código {}, após {} s",
                        conexao.getInvestidor().getId(), conexao.getId(), motivo, codigoFechamento,
                        conexao.duracao().toSeconds());
            }
        });
    }

    @Override
    @Transactional
    public int encerrarAbertas(MotivoDesconexao motivo) {
        int encerradas = conexaoRepository.encerrarAbertas(inicializadoEm, Instant.now(), motivo);
        if (encerradas > 0) {
            log.warn("{} conexões que estavam abertas foram registradas como encerradas ({})", encerradas, motivo);
        }
        return encerradas;
    }

    @Override
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResult<List<ConexaoDTO.Response.Conexao>>> listar(Long investidorId, String sessaoId) {
        var conexoes = conexaoRepository.buscarDoInvestidor(investidorId, PageRequest.of(0, LIMITE_HISTORICO)).stream()
                .map(conexao -> ConexoesUtil.paraResponse(conexao, sessaoId))
                .toList();
        return listaResult.resultSucesso(HttpStatus.OK, conexoes);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ResponseEntity<ApiResult<ConexaoDTO.Response.Recuperacao>> recuperar(Long investidorId, String sessaoId) {
        var investidor = usuarioRepository.findById(investidorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Investidor não encontrado"));
        var carteira = posicaoRepository.consultarPorUsuario(investidorId).stream()
                .map(InvestidoresUtil::paraResponse)
                .toList();
        var pendentes = ordemRepository.buscarDoInvestidorPorStatus(investidorId, StatusOrdem.PENDENTE).stream()
                .map(OrdensUtil::paraResponse)
                .toList();
        var ultimaDesconexao = sessaoId == null ? null : conexaoRepository
                .buscarDesconexoesDaSessao(investidorId, sessaoId, PageRequest.of(0, 1)).stream()
                .findFirst().orElse(null);
        var negociacoes = ultimaDesconexao == null ? List.<NegociacaoDTO.Response.DoInvestidor>of()
                : negociacaoRepository.buscarDoInvestidorDesde(investidorId, ultimaDesconexao.getDesconectadaEm(),
                        PageRequest.of(0, LIMITE_NEGOCIACOES)).stream()
                .map(negociacao -> NegociacoesUtil.paraInvestidor(negociacao, investidorId))
                .toList();
        var estado = new ConexaoDTO.Response.Recuperacao(investidor.getId(), investidor.getNome(),
                InvestidoresUtil.paraSaldo(investidor), carteira, pendentes,
                ultimaDesconexao == null ? null : ConexoesUtil.paraResponse(ultimaDesconexao, sessaoId),
                negociacoes, Instant.now());
        log.info("Estado do investidor {} recuperado: {} posições, {} ordens pendentes, {} negociações desde a última desconexão",
                investidorId, carteira.size(), pendentes.size(), negociacoes.size());
        return recuperacaoResult.resultSucesso(HttpStatus.OK, estado);
    }
}
