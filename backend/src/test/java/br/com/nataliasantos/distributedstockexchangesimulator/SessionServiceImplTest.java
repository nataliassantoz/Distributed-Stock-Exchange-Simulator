package br.com.nataliasantos.distributedstockexchangesimulator;

import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.session.impl.SessionServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:session_service;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password="
})
class SessionServiceImplTest {
    @Autowired SessionServiceImpl service;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void limpar() {
        jdbc.update("delete from spring_session");
    }

    @Test
    void consultaSessoesPersistidasEIsolaUsuarios() {
        inserir("primeira", "1", 1_000, 60_000);
        inserir("segunda", "1", 2_000, 60_000);
        inserir("outro", "2", 3_000, 60_000);

        assertEquals(List.of("primeira", "segunda"), service.listar(1L).stream().map(s -> s.idSessao()).toList());
        var primeira = service.consultar("primeira", 1L);
        assertEquals(1L, primeira.idUsuario());
        assertEquals("ATIVA", primeira.status());
        assertEquals(1_000, primeira.dataHoraConexao().toEpochMilli());
        assertThrows(ResponseStatusException.class, () -> service.consultar("primeira", 2L));
        assertThrows(ResponseStatusException.class, () -> service.consultar(null, 1L));
        assertThrows(ResponseStatusException.class, () -> service.consultar("inexistente", 1L));
    }

    @Test
    void listagemGlobalIgnoraSessoesExpiradasEAnonimas() {
        inserir("ativa", "1", 1_000, 60_000);
        inserir("expirada", "2", 1_000, -1_000);
        inserir("anonima", null, 1_000, 60_000);

        var ativas = service.listarAtivas();
        assertEquals(1, ativas.size());
        assertEquals("ativa", ativas.getFirst().idSessao());
        assertTrue(service.listar(2L).isEmpty());
        assertThrows(ResponseStatusException.class, () -> service.consultar("expirada", 2L));
    }

    @Test
    void registrarIndexaASessaoPeloInvestidor() {
        var conexao = new MockHttpSession(null, "sessao-registrada");
        var sessao = service.registrar(conexao, 7L);
        assertEquals("sessao-registrada", sessao.idSessao());
        assertEquals(7L, sessao.idUsuario());
        assertEquals("7", conexao.getAttribute(FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME));
    }

    @Test
    void rejeitaIdentificadoresInvalidos() {
        assertThrows(IllegalArgumentException.class, () -> service.registrar(null, 1L));
        assertThrows(IllegalArgumentException.class, () -> service.registrar(new MockHttpSession(null, " "), 1L));
        assertThrows(IllegalArgumentException.class, () -> service.registrar(new MockHttpSession(), null));
        assertThrows(IllegalArgumentException.class, () -> service.registrar(new MockHttpSession(), 0L));
    }

    private void inserir(String id, String usuario, long criadaEm, long expiraEmMilissegundos) {
        var agora = System.currentTimeMillis();
        jdbc.update("""
                insert into spring_session (primary_id, session_id, creation_time, last_access_time,
                    max_inactive_interval, expiry_time, principal_name)
                values (?, ?, ?, ?, 1800, ?, ?)
                """, UUID.randomUUID().toString(), id, criadaEm, agora, agora + expiraEmMilissegundos, usuario);
    }
}
