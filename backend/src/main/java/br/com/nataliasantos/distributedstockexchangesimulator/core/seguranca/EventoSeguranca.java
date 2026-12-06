package br.com.nataliasantos.distributedstockexchangesimulator.core.seguranca;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum EventoSeguranca {
    ACESSO_NEGADO("Tentativa de acessar ou alterar recurso de outro investidor"),
    CAMPO_NAO_PERMITIDO("Requisição com campo que o cliente não pode definir"),
    CSRF_INVALIDO("Requisição de alteração sem token CSRF válido"),
    LOGIN_RECUSADO("Login com credenciais inválidas"),
    LOGIN_BLOQUEADO("Login bloqueado após tentativas seguidas com senha errada");

    private final String descricao;
}
