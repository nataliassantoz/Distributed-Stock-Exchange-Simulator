package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.session.utils;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.session.SessionDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.session.Session;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public final class SessionUtil {
    private SessionUtil() {}

    public static String identificadorPublico(String idSessao) {
        if (idSessao == null) {
            return null;
        }
        try {
            var hash = MessageDigest.getInstance("SHA-256").digest(idSessao.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 8);
        } catch (NoSuchAlgorithmException erro) {
            throw new IllegalStateException(erro);
        }
    }

    public static SessionDTO.Response.Sessao resposta(Session session) {
        return new SessionDTO.Response.Sessao(identificadorPublico(session.idSessao()), session.idUsuario(),
                session.dataHoraConexao(), session.status());
    }
}
