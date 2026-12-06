package br.com.nataliasantos.distributedstockexchangesimulator.api.controller.conexoes;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.conexao.ConexaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.conexoes.ConexoesService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/conexoes")
@RequiredArgsConstructor
public class ConexoesController {
    private final ConexoesService service;

    @Operation(summary = "Lista as conexões em tempo real do investidor autenticado, com o motivo de cada desconexão")
    @GetMapping
    public ResponseEntity<ApiResult<List<ConexaoDTO.Response.Conexao>>> listar(
            HttpServletRequest request, Authentication authentication) {
        return service.listar(Long.valueOf(authentication.getName()), idSessao(request));
    }

    @Operation(summary = "Recupera saldo, carteira, ordens pendentes e negociações ocorridas desde a última desconexão")
    @GetMapping("/recuperacao")
    public ResponseEntity<ApiResult<ConexaoDTO.Response.Recuperacao>> recuperar(
            HttpServletRequest request, Authentication authentication) {
        return service.recuperar(Long.valueOf(authentication.getName()), idSessao(request));
    }

    private String idSessao(HttpServletRequest request) {
        var sessao = request.getSession(false);
        return sessao == null ? null : sessao.getId();
    }
}
