package br.com.nataliasantos.distributedstockexchangesimulator.core.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum MotivoDesconexao {
    ENCERRADA_PELO_CLIENTE("O cliente encerrou a conexão"),
    QUEDA_DE_REDE("A conexão caiu sem aviso do cliente"),
    SEM_RESPOSTA("O cliente parou de responder ao heartbeat do servidor"),
    SESSAO_INVALIDA("A sessão do investidor expirou ou foi encerrada"),
    ERRO("Erro de transporte na conexão"),
    REINICIO_SERVIDOR("O servidor foi encerrado ou reiniciado");

    private final String descricao;
}
