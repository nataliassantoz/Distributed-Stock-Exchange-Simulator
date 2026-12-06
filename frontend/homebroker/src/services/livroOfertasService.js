import api from './api'

function paraOferta(oferta) {
  return {
    id: oferta.id,
    preco: Number(oferta.preco),
    quantidade: Number(oferta.quantidadeRestante),
  }
}

function paraNumeroOuNulo(valor) {
  return valor === null || valor === undefined ? null : Number(valor)
}

const livroOfertasService = {
  async consultar(ativoId) {
    const response = await api.get(`/ativos/${ativoId}/livro-ofertas`)
    const livro = response.data?.dados ?? {}
    const bestBid = paraNumeroOuNulo(livro.bestBid)
    const bestAsk = paraNumeroOuNulo(livro.bestAsk)

    return {
      ativoId: livro.ativo ?? ativoId,
      compras: (livro.compras ?? []).map(paraOferta),
      vendas: (livro.vendas ?? []).map(paraOferta),
      bestBid,
      bestAsk,
      spread: bestBid !== null && bestAsk !== null ? bestAsk - bestBid : null,
    }
  },

  interpretarErro(err) {
    const resultado = { mensagem: '', sessaoExpirada: false }

    if (!err?.response) {
      resultado.mensagem = 'Não foi possível se comunicar com o servidor para carregar o livro de ofertas.'
      return resultado
    }

    const { status, data } = err.response

    switch (status) {
      case 401:
        resultado.sessaoExpirada = true
        resultado.mensagem = 'Sua sessão expirou. Faça login novamente para ver o livro de ofertas.'
        break
      case 404:
        resultado.mensagem = data?.msgUsuario || 'Ativo não encontrado.'
        break
      case 502:
      case 503:
      case 504:
        resultado.mensagem = 'Servidor indisponível no momento. Tente novamente em instantes.'
        break
      default:
        resultado.mensagem = status >= 500
          ? 'Erro interno no servidor ao carregar o livro de ofertas.'
          : data?.msgUsuario || 'Não foi possível carregar o livro de ofertas.'
    }

    return resultado
  },
}

export default livroOfertasService
