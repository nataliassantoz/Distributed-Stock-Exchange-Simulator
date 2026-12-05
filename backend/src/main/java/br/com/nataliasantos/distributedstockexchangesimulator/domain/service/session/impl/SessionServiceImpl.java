package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.session.impl;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.session.Session;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SessionServiceImpl {
    private static final String CONSULTA = """
            select session_id, principal_name, creation_time
            from spring_session
            where principal_name is not null and expiry_time > ?
            """;
    private static final RowMapper<Session> MAPEADOR = (linha, numero) -> new Session(
            linha.getString("session_id").strip(), Long.valueOf(linha.getString("principal_name")),
            Instant.ofEpochMilli(linha.getLong("creation_time")), "ATIVA");

    private final JdbcTemplate jdbc;

    public Session registrar(HttpSession conexao, Long idUsuario) {
        var idSessao = conexao == null ? null : conexao.getId();
        if (idSessao == null || idSessao.isBlank() || idUsuario == null || idUsuario <= 0) {
            throw new IllegalArgumentException("Sessão e usuário válidos são obrigatórios");
        }
        conexao.setAttribute(FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME, idUsuario.toString());
        return new Session(idSessao, idUsuario, Instant.ofEpochMilli(conexao.getCreationTime()), "ATIVA");
    }

    public Session consultar(String idSessao, Long idUsuario) {
        if (idSessao == null || idUsuario == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sessão ativa não encontrada");
        }
        return jdbc.query(CONSULTA + " and session_id = ? and principal_name = ?", MAPEADOR,
                        System.currentTimeMillis(), idSessao, idUsuario.toString())
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Sessão ativa não encontrada"));
    }

    public List<Session> listar(Long idUsuario) {
        return jdbc.query(CONSULTA + " and principal_name = ?", MAPEADOR,
                        System.currentTimeMillis(), idUsuario.toString()).stream()
                .sorted(Comparator.comparing(Session::dataHoraConexao).thenComparing(Session::idSessao))
                .toList();
    }

    public List<Session> listarAtivas() {
        return jdbc.query(CONSULTA, MAPEADOR, System.currentTimeMillis()).stream()
                .sorted(Comparator.comparing(Session::idUsuario).thenComparing(Session::dataHoraConexao))
                .toList();
    }
}
