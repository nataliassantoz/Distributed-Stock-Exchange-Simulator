package br.com.nataliasantos.distributedstockexchangesimulator.core.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum PerfilAgente {
    CONSERVADOR("Agente Conservador",
            "Formador de mercado. Mantém uma oferta de compra 1% abaixo e uma de venda 1% acima do preço de referência, "
                    + "com 1 a 3 ações, e reposiciona as ofertas quando a referência se afasta mais de 1,5%."),
    AGRESSIVO("Agente Agressivo",
            "Seguidor de tendência. Compra ou vende de 5 a 15 ações contra a melhor oferta do livro quando o preço se "
                    + "afasta 2% da referência ou os últimos negócios variam 1% em relação à média. Não deixa ordens paradas no livro.");

    private final String nome;
    private final String estrategia;
}
