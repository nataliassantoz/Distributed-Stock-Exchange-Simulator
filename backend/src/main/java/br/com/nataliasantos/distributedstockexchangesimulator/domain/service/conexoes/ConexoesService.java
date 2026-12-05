package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.conexoes;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.conexao.ConexaoDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.MotivoDesconexao;
import org.springframework.http.ResponseEntity;

import java.util.List;

public interface ConexoesService {
    void registrarAbertura(Long investidorId, String sessaoId, String conexaoId);

    void registrarEncerramento(String conexaoId, MotivoDesconexao motivo, Integer codigoFechamento);

    int encerrarAbertas(MotivoDesconexao motivo);

    ResponseEntity<ApiResult<List<ConexaoDTO.Response.Conexao>>> listar(Long investidorId, String sessaoId);

    ResponseEntity<ApiResult<ConexaoDTO.Response.Recuperacao>> recuperar(Long investidorId, String sessaoId);
}
