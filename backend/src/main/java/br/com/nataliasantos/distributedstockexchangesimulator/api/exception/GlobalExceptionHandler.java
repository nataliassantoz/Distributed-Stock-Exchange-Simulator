package br.com.nataliasantos.distributedstockexchangesimulator.api.exception;

import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResultUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import br.com.nataliasantos.distributedstockexchangesimulator.core.seguranca.AuditoriaSeguranca;
import br.com.nataliasantos.distributedstockexchangesimulator.core.seguranca.EventoSeguranca;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

import java.util.LinkedHashMap;

@RestControllerAdvice
@RequiredArgsConstructor
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private final ApiResultUtil<Object> resultUtil;
    private final AuditoriaSeguranca auditoria;
    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException exception,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var errors = new LinkedHashMap<String, String>();
        exception.getBindingResult().getFieldErrors().forEach(error ->
                errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        var problem = ProblemDetail.forStatusAndDetail(status, "Dados inválidos");
        problem.setTitle("Erro de validação");
        problem.setProperty("erros", errors);
        return handleExceptionInternal(exception, problem, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleErrorResponseException(ErrorResponseException exception,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String detail = "Não foi possível processar a solicitação";
        if (exception instanceof ResponseStatusException responseStatus && responseStatus.getReason() != null) {
            detail = responseStatus.getReason();
        }
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        return handleExceptionInternal(exception, problem, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException exception,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (exception.getMostSpecificCause() instanceof UnrecognizedPropertyException campo) {
            var usuario = request.getUserPrincipal();
            auditoria.registrar(EventoSeguranca.CAMPO_NAO_PERMITIDO,
                    usuario == null ? null : Long.valueOf(usuario.getName()),
                    "campo", campo.getPropertyName(), "rota", request.getDescription(false).replace("uri=", ""));
            var problem = ProblemDetail.forStatusAndDetail(status,
                    "O campo '" + campo.getPropertyName() + "' não é aceito nesta operação");
            problem.setTitle("Requisição inválida");
            return handleExceptionInternal(exception, problem, headers, status, request);
        }
        var problem = ProblemDetail.forStatusAndDetail(status, "Corpo da requisição ausente ou JSON inválido");
        problem.setTitle("Requisição inválida");
        return handleExceptionInternal(exception, problem, headers, status, request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Object> conflito(DataIntegrityViolationException exception, WebRequest request) {
        LOG.warn("Operação rejeitada por conflito de integridade: {}", exception.getMostSpecificCause().getMessage());
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "A operação conflita com outra já registrada. Atualize os dados e tente novamente.");
        return handleExceptionInternal(exception, problem, new HttpHeaders(), HttpStatus.CONFLICT, request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> inesperado(Exception exception, WebRequest request) {
        LOG.error("Erro inesperado ao processar requisição", exception);
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "Ocorreu um erro interno. Tente novamente mais tarde.");
        problem.setTitle("Erro interno");
        return handleExceptionInternal(exception, problem, new HttpHeaders(), HttpStatus.INTERNAL_SERVER_ERROR, request);
    }

    @Override
    protected ResponseEntity<Object> createResponseEntity(Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        var problem = body instanceof ProblemDetail detail ? detail : ProblemDetail.forStatus(status);
        var result = resultUtil.resultErro(HttpStatus.valueOf(status.value()), null,
                problem.getDetail(), problem.getProperties());
        var responseHeaders = new HttpHeaders();
        responseHeaders.putAll(headers);
        responseHeaders.setContentType(MediaType.APPLICATION_JSON);
        return new ResponseEntity<>(result.getBody(), responseHeaders, status);
    }
}
