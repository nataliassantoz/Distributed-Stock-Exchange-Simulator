package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.investidores.impl;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.investidor.InvestidorDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResultUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.session.Session;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.carteira.PosicaoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.usuario.UsuarioRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.investidores.InvestidoresService;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.investidores.utils.InvestidoresUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.session.impl.SessionServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import static org.springframework.http.HttpStatus.OK;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InvestidoresServiceImpl implements InvestidoresService {
    private final SessionServiceImpl sessionService;
    private final UsuarioRepository usuarioRepository;
    private final PosicaoRepository posicaoRepository;
    private final ApiResultUtil<List<InvestidorDTO.Response.Investidor>> resultUtil;
    private final ApiResultUtil<List<InvestidorDTO.Response.Ativo>> ativosResult;
    private final ApiResultUtil<InvestidorDTO.Response.Saldo> saldoResult;

    @Override
    public ResponseEntity<ApiResult<List<InvestidorDTO.Response.Investidor>>> consultar() {
        var sessoes = sessionService.listarAtivas().stream()
                .collect(Collectors.groupingBy(Session::idUsuario));
        var investidores = usuarioRepository.findAllById(sessoes.keySet()).stream()
                .map(usuario -> InvestidoresUtil.paraResponse(usuario, sessoes.get(usuario.getId())))
                .sorted(Comparator.comparing(InvestidorDTO.Response.Investidor::idUsuario))
                .toList();
        return resultUtil.resultSucesso(OK, investidores);
    }

    @Override
    public ResponseEntity<ApiResult<List<InvestidorDTO.Response.Ativo>>> consultarAtivos(
            String idSessao, Long idUsuario) {

        var sessao = sessionService.consultar(idSessao, idUsuario);

        var ativos = posicaoRepository.consultarPorUsuario(sessao.idUsuario())
                .stream()
                .map(InvestidoresUtil::paraResponse)
                .toList();

        if (ativos.isEmpty()) {
            return ativosResult.resultSucesso(
                    OK, "Você ainda não possui ativos em sua carteira. "
                            + "Explore os ativos disponíveis no mercado para começar a investir.", ativos
            );
        }

        return ativosResult.resultSucesso(OK, ativos);
    }

    @Override
    public ResponseEntity<ApiResult<InvestidorDTO.Response.Saldo>> consultarSaldo(String idSessao, Long idUsuario) {
        var sessao = sessionService.consultar(idSessao, idUsuario);
        var usuario = usuarioRepository.findById(sessao.idUsuario())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Investidor não encontrado"));
        return saldoResult.resultSucesso(OK, InvestidoresUtil.paraSaldo(usuario));
    }
}
