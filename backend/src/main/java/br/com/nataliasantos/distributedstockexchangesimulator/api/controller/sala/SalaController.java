package br.com.nataliasantos.distributedstockexchangesimulator.api.controller.sala;

import br.com.nataliasantos.distributedstockexchangesimulator.api.dto.sala.SalaDTO;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResult;
import br.com.nataliasantos.distributedstockexchangesimulator.api.utils.ApiResultUtil;
import br.com.nataliasantos.distributedstockexchangesimulator.api.websocket.MercadoWebSocketHandler;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sala")
@RequiredArgsConstructor
public class SalaController {
    private final MercadoWebSocketHandler tempoReal;
    private final ApiResultUtil<SalaDTO.Response.Sala> resultUtil;

    @GetMapping
    @Operation(summary = "Lista os investidores presentes na sala do mercado, isto é, com o tempo real conectado")
    public ResponseEntity<ApiResult<SalaDTO.Response.Sala>> consultar(Authentication authentication) {
        var investidor = Long.valueOf(authentication.getName());
        var participantes = tempoReal.participantes().stream()
                .map(presenca -> new SalaDTO.Response.Participante(presenca.investidorId(), presenca.nome(),
                        presenca.entrouEm()))
                .toList();
        boolean presente = participantes.stream().anyMatch(participante -> participante.investidorId().equals(investidor));
        return resultUtil.resultSucesso(HttpStatus.OK, new SalaDTO.Response.Sala(presente, participantes.size(), participantes));
    }
}
