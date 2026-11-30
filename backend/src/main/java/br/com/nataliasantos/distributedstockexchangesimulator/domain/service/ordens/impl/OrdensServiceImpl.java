package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ordens.impl;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.ordem.OrdemDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResultUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.StatusOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.ordem.Ordem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.usuario.Usuario;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.carteira.PosicaoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ordem.OrdemRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.usuario.UsuarioRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ordens.OrdensService;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ordens.utils.OrdensUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
public class OrdensServiceImpl implements OrdensService {
    private final UsuarioRepository usuarioRepository;
    private final AtivoRepository ativoRepository;
    private final OrdemRepository ordemRepository;
    private final PosicaoRepository posicaoRepository;
    private final ApiResultUtil<OrdemDTO.Response.Ordem> resultUtil;

    @Override
    @Transactional
    public ResponseEntity<ApiResult<OrdemDTO.Response.Ordem>> registrar(Long idInvestidor, OrdemDTO.Request.Cadastro request) {

        var ativo = ativoRepository.buscarParaAtualizacao(request.ativo())
                .orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.NOT_FOUND, "Ativo não encontrado"));

        var investidor = usuarioRepository.buscarParaAtualizacao(idInvestidor)
                .orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Investidor não encontrado"));

        int quantidade = request.quantidade().intValueExact();

        if (request.tipo() == TipoOrdem.COMPRA) {
            reservarSaldo(investidor, request.preco().multiply(BigDecimal.valueOf(quantidade)));
        } else {
            reservarAtivo(investidor.getId(), ativo.getId(), quantidade);
        }

        var ordem = new Ordem(investidor, ativo, request.tipo(), quantidade, request.preco(),
                ativo.proximaSequenciaOrdem());
        ordem.ativarReserva();
        return resultUtil.resultSucesso(HttpStatus.CREATED, OrdensUtil.paraResponse(ordemRepository.save(ordem)));
    }

    @Override
    @Transactional
    public ResponseEntity<ApiResult<OrdemDTO.Response.Ordem>> cancelar(Long idInvestidor, Long idOrdem) {
        var idAtivo = ordemRepository.buscarAtivoDaOrdem(idOrdem, idInvestidor)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ordem não encontrada"));

        ativoRepository.buscarParaAtualizacao(idAtivo)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ativo não encontrado"));

        var ordem = ordemRepository.findById(idOrdem)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ordem não encontrada"));

        if (ordem.getStatus() != StatusOrdem.CANCELADA) {
            if (ordem.getStatus() != StatusOrdem.PENDENTE || ordem.getQuantidadeRestante() <= 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A ordem não está aberta para cancelamento");
            }
            if (ordem.isReservaAtiva()) {
                liberarReserva(idInvestidor, idAtivo, ordem);
            }
            ordem.cancelar();
        }

        return resultUtil.resultSucesso(HttpStatus.OK, OrdensUtil.paraResponse(ordem));
    }

    private void liberarReserva(Long idInvestidor, Long idAtivo, Ordem ordem) {
        int quantidade = ordem.getQuantidadeRestante();
        if (ordem.getTipo() == TipoOrdem.COMPRA) {
            var investidor = usuarioRepository.buscarParaAtualizacao(idInvestidor)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Investidor não encontrado"));
            var valor = ordem.getPreco().multiply(BigDecimal.valueOf(quantidade));
            if (investidor.getSaldoReservado().compareTo(valor) < 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Saldo reservado insuficiente para cancelar a ordem");
            }
            investidor.setSaldoReservado(investidor.getSaldoReservado().subtract(valor));
        } else {
            var posicao = posicaoRepository.findByUsuarioIdAndAtivoId(idInvestidor, idAtivo)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Posição da ordem não encontrada"));
            if (posicao.getQuantidadeReservada() < quantidade) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Quantidade reservada insuficiente para cancelar a ordem");
            }
            posicao.liberarReserva(quantidade);
        }
    }

    private void reservarSaldo(Usuario investidor, BigDecimal valor) {
        var saldoDisponivel = investidor.getSaldoCaixa().subtract(investidor.getSaldoReservado());
        if (saldoDisponivel.compareTo(valor) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Saldo disponível insuficiente para a compra");
        }
        investidor.setSaldoReservado(investidor.getSaldoReservado().add(valor));
    }

    private void reservarAtivo(Long idInvestidor, Long idAtivo, int quantidade) {
        var posicao = posicaoRepository.findByUsuarioIdAndAtivoId(idInvestidor, idAtivo).orElse(null);
        if (posicao == null || posicao.getQuantidadeDisponivel() < quantidade) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Quantidade disponível insuficiente para a venda");
        }
        posicao.reservar(quantidade);
    }
}
