package br.com.nataliasantos.distributedstockexchangesimulator.api.controller.autenticacao;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.usuario.UsuarioDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.session.impl.SessionServiceImpl;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.autenticacao.AutenticacaoService;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResultUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.core.seguranca.AuditoriaSeguranca;
import br.com.nataliasantos.distributedstockexchangesimulator.core.seguranca.EventoSeguranca;
import br.com.nataliasantos.distributedstockexchangesimulator.core.seguranca.ProtecaoLogin;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.session.utils.SessionUtil;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AutenticacaoController {

    private final AutenticacaoService service;
    private final SessionServiceImpl sessionServiceImpl;
    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository contextRepository;
    private final ProtecaoLogin protecaoLogin;
    private final AuditoriaSeguranca auditoria;

    private final ApiResultUtil<CsrfToken> csrfResult;
    private final ApiResultUtil<UsuarioDTO.Response.Usuario> usuarioResult;
    private final ApiResultUtil<UsuarioDTO.Response.Sessao> sessaoResult;

    @GetMapping("/csrf")
    public ResponseEntity<ApiResult<CsrfToken>> csrf(CsrfToken token) {
        return csrfResult.resultSucesso(HttpStatus.OK, token);
    }

    @PostMapping("/cadastro")
    public ResponseEntity<ApiResult<UsuarioDTO.Response.Usuario>> cadastrar(@Valid @RequestBody UsuarioDTO.Request.Cadastro request) {
        return usuarioResult.resultSucesso(HttpStatus.CREATED, service.cadastrar(request));
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResult<UsuarioDTO.Response.Sessao>> login(@Valid @RequestBody UsuarioDTO.Request.Login credentials,
                                          HttpServletRequest request, HttpServletResponse response) {
        var email = AutenticacaoService.normalizarEmail(credentials.getEmail());
        var bloqueio = protecaoLogin.bloqueioRestante(email);
        if (bloqueio.isPresent()) {
            long segundos = Math.max(1, bloqueio.get().toSeconds());
            auditoria.registrar(EventoSeguranca.LOGIN_BLOQUEADO, null, "email", email, "segundosRestantes", segundos);
            response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(segundos));
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Muitas tentativas de login com senha incorreta. Tente novamente em " + minutos(segundos) + ".");
        }
        final Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(email, credentials.getSenha()));
        } catch (AuthenticationException exception) {
            var falha = protecaoLogin.registrarFalha(email);
            auditoria.registrar(falha.bloqueou() ? EventoSeguranca.LOGIN_BLOQUEADO : EventoSeguranca.LOGIN_RECUSADO,
                    null, "email", email, "falhasSeguidas", falha.falhas());
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Credenciais inválidas");
        }
        protecaoLogin.limpar(email);
        request.getSession(true);
        request.changeSessionId();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
        sessionServiceImpl.registrar(request.getSession(), Long.valueOf(authentication.getName()));
        return sessaoResult.resultSucesso(HttpStatus.OK, new UsuarioDTO.Response.Sessao(
                SessionUtil.identificadorPublico(request.getSession().getId()),
                service.identificar(Long.valueOf(authentication.getName()))));
    }

    private static String minutos(long segundos) {
        long minutos = (segundos + 59) / 60;
        return minutos == 1 ? "1 minuto" : minutos + " minutos";
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResult<UsuarioDTO.Response.Usuario>> identificar(Authentication authentication) {
        return usuarioResult.resultSucesso(HttpStatus.OK, service.identificar(Long.valueOf(authentication.getName())));
    }
}
