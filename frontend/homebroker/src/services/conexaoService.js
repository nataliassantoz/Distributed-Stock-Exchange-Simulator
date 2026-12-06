import api from './api'

function paraPosicao(ativo) {
  return {
    ativoId: ativo.id ?? null,
    ticker: ativo.codigo,
    nome: ativo.nome,
    quantidade: Number(ativo.quantidade ?? 0),
    precoAtual: Number(ativo.precoAtual ?? 0),
    quantidadeReservada: ativo.quantidadeReservada ?? null,
    precoMedio: ativo.precoMedio == null ? null : Number(ativo.precoMedio),
  }
}

function paraSaldo(saldo = {}) {
  return {
    saldoCaixa: Number(saldo.saldoCaixa ?? 0),
    saldoReservado: Number(saldo.saldoReservado ?? 0),
    saldoDisponivel: Number(saldo.saldoDisponivel ?? 0),
  }
}

const conexaoService = {
  async recuperarEstado() {
    const response = await api.get('/conexoes/recuperacao')
    const dados = response.data?.dados ?? {}
    const negociacoes = Array.isArray(dados.negociacoesDesdeDesconexao) ? dados.negociacoesDesdeDesconexao : []
    return {
      saldo: paraSaldo(dados.saldo),
      carteira: (Array.isArray(dados.carteira) ? dados.carteira : []).map(paraPosicao),
      ordensPendentes: Array.isArray(dados.ordensPendentes) ? dados.ordensPendentes : [],
      ultimaDesconexao: dados.ultimaDesconexao ?? null,
      negociacoes: negociacoes.map((n) => ({
        id: n.id,
        ticker: n.codigoAtivo,
        lado: n.lado,
        quantidade: Number(n.quantidade),
        preco: Number(n.preco),
      })),
      recuperadoEm: dados.recuperadoEm,
    }
  },
}

export default conexaoService
