package br.com.nataliasantos.distributedstockexchangesimulator.core.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum EtapaOrdem {
    ORDER_RECEIVED("Ordem recebida"),
    ORDER_DUPLICATE("Reenvio identificado; ordem existente devolvida"),
    ORDER_REJECTED("Ordem recusada"),
    RESERVE_CREATED("Saldo ou ações reservados"),
    ORDER_REGISTERED("Ordem registrada com sequência de chegada"),
    MATCH_FOUND("Contrapartes compatíveis encontradas"),
    TRADE_EXECUTED("Negociação executada"),
    ORDER_BOOKED("Ordem aguardando no livro de ofertas"),
    ORDER_PARTIALLY_FILLED("Ordem executada parcialmente"),
    ORDER_FILLED("Ordem executada integralmente"),
    CANCEL_REQUESTED("Cancelamento solicitado"),
    RESERVE_RELEASED("Reserva liberada"),
    ORDER_CANCELLED("Ordem cancelada"),
    CLIENTS_NOTIFIED("Clientes notificados em tempo real");

    private final String descricao;
}
