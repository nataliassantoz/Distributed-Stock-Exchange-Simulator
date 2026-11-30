package br.com.nataliasantos.distributedstockexchangesimulator.domain.service.orderbook;

import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.StatusOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.core.enums.TipoOrdem;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.entity.orderbook.OrderBook;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ativo.AtivoRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.repository.ordem.OrdemRepository;
import br.com.nataliasantos.distributedstockexchangesimulator.domain.service.ordens.utils.OrdensUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;

@Service
@RequiredArgsConstructor
public class OrderBookService {
    private final AtivoRepository ativoRepository;
    private final OrdemRepository ordemRepository;

    @Transactional(readOnly = true)
    public OrderBook consultar(Long ativoId) {
        if (!ativoRepository.existsById(ativoId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Ativo não encontrado");
        }

        var compras = new ArrayList<OrderBook.Oferta>();
        var vendas = new ArrayList<OrderBook.Oferta>();
        for (var ordem : ordemRepository.buscarOfertas(ativoId, StatusOrdem.PENDENTE, TipoOrdem.COMPRA)) {
            var lado = ordem.getTipo() == TipoOrdem.COMPRA ? compras : vendas;
            lado.add(OrdensUtil.paraOferta(ordem));
        }

        return new OrderBook(ativoId, new OrderBook.BuyOrders(compras), new OrderBook.SellOrders(vendas));
    }
}
