import api from './api'

function paraNegociacao(negociacao) {
  return {
    id: negociacao.id,
    ativoId: negociacao.ativo,
    ticker: negociacao.codigoAtivo,
    lado: negociacao.lado ?? null,
    ordemId: negociacao.ordem ?? null,
    quantidade: Number(negociacao.quantidade),
    preco: Number(negociacao.preco),
    valor: negociacao.valor == null ? Number(negociacao.preco) * Number(negociacao.quantidade) : Number(negociacao.valor),
    executadaEm: negociacao.executadaEm,
  }
}

const negociacaoService = {
  async listarDoAtivo(ativoId) {
    const response = await api.get(`/ativos/${ativoId}/negociacoes`)
    const lista = Array.isArray(response.data?.dados) ? response.data.dados : []
    return lista.map(paraNegociacao)
  },

  async listarMinhas() {
    const response = await api.get('/mercado/investidores/me/negociacoes', { baseURL: '' })
    const lista = Array.isArray(response.data?.dados) ? response.data.dados : []
    return lista.map(paraNegociacao)
  },
}

export default negociacaoService
