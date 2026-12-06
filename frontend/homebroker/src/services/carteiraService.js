import api from './api'

const carteiraService = {
  async obterCarteira() {
    const response = await api.get('/mercado/investidores/me/ativos', { baseURL: '' })
    const lista = Array.isArray(response.data?.dados) ? response.data.dados : []

    return lista.map((ativo) => ({
      ativoId: ativo.id ?? null,
      ticker: ativo.codigo,
      nome: ativo.nome,
      quantidade: Number(ativo.quantidade ?? 0),
      precoAtual: Number(ativo.precoAtual ?? 0),
      quantidadeReservada: ativo.quantidadeReservada ?? null,
      precoMedio: ativo.precoMedio == null ? null : Number(ativo.precoMedio),
    }))
  },

  async obterSaldo() {
    const response = await api.get('/mercado/investidores/me/saldo', { baseURL: '' })
    const saldo = response.data?.dados ?? {}

    return {
      saldoCaixa: Number(saldo.saldoCaixa ?? 0),
      saldoReservado: Number(saldo.saldoReservado ?? 0),
      saldoDisponivel: Number(saldo.saldoDisponivel ?? 0),
    }
  },
}

export default carteiraService
