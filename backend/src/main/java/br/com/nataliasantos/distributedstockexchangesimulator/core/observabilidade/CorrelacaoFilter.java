package br.com.nataliasantos.distributedstockexchangesimulator.core.observabilidade;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelacaoFilter extends OncePerRequestFilter {
    public static final String CABECALHO = "X-Correlation-Id";
    public static final String CHAVE_MDC = "correlacaoId";
    private static final Pattern VALIDO = Pattern.compile("[A-Za-z0-9_-]{8,64}");

    public static String atual() {
        return MDC.get(CHAVE_MDC);
    }

    public static String novo() {
        return UUID.randomUUID().toString();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var recebido = request.getHeader(CABECALHO);
        var correlacao = recebido != null && VALIDO.matcher(recebido).matches() ? recebido : novo();
        MDC.put(CHAVE_MDC, correlacao);
        response.setHeader(CABECALHO, correlacao);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(CHAVE_MDC);
        }
    }
}
