import api from './api'

const CAMPOS_ORDEM = ['ativo', 'tipo', 'quantidade', 'preco']

const ordemService = {
  async listarAtivos() {
    const response = await api.get('/ativos')
    const payload = response.data?.dados ?? response.data
    const lista = Array.isArray(payload) ? payload : []

    return lista.map((a) => ({
      id: a.id ?? null,
      ticker: a.ticker || a.codigo,
      codigo: a.codigo || a.ticker,
      nome: a.nome,
      precoAtual: Number(a.precoAtual),
    }))
  },

  /**
   * Envia uma ordem de compra ou venda para o backend.
   * Payload esperado pelo backend (OrdemDTO.Request.Cadastro):
   * { ativo: Long, tipo: 'COMPRA'|'VENDA', quantidade: Integer, preco: BigDecimal }
   */
  async enviarOrdem(payload) {
    const requestBody = {
      ativo: Number(payload.ativo),
      tipo: payload.tipo,
      quantidade: Number(payload.quantidade),
      preco: Number(Number(payload.preco).toFixed(2)),
    }

    const response = await api.post('/ordens', requestBody, { baseURL: '' })
    const ordem = response.data?.dados ?? {}
    const operacao = ordem.tipo === 'VENDA' ? 'venda' : 'compra'

    return {
      mensagem: `Ordem de ${operacao} de ${ordem.quantidade} ${payload.ticker} registrada e aguardando execução.`,
      id: ordem.id,
      ativo: ordem.ativo,
      ticker: payload.ticker,
      tipo: ordem.tipo,
      quantidade: ordem.quantidade,
      preco: ordem.preco,
      status: ordem.status,
      criadoEm: ordem.dataHora,
    }
  },

  interpretarErro(err) {
    const resultado = { mensagem: '', errosCampos: {}, sessaoExpirada: false }

    if (!err?.response) {
      resultado.mensagem = err?.code === 'ECONNABORTED'
        ? 'O servidor demorou para responder e a ordem pode ter sido registrada. Aguarde antes de reenviar.'
        : 'Não foi possível se comunicar com o servidor. Verifique sua conexão e tente novamente.'
      return resultado
    }

    const { status, data } = err.response
    const detalhes = data?.dados && typeof data.dados === 'object' ? data.dados : {}
    const errosBackend = detalhes.erros && typeof detalhes.erros === 'object' ? detalhes.erros : {}

    for (const campo of CAMPOS_ORDEM) {
      if (errosBackend[campo]) resultado.errosCampos[campo] = errosBackend[campo]
    }

    switch (status) {
      case 400:
        resultado.mensagem = Object.keys(resultado.errosCampos).length
          ? 'A ordem não foi aceita. Corrija os campos destacados.'
          : data?.msgUsuario || 'Dados da ordem inválidos.'
        break
      case 401:
        resultado.sessaoExpirada = true
        resultado.mensagem = 'Sua sessão expirou. Faça login novamente para enviar ordens.'
        break
      case 403:
        resultado.mensagem = 'O servidor recusou a requisição por segurança. Tente enviar novamente.'
        break
      case 404:
        resultado.mensagem = data?.msgUsuario || 'Ativo não encontrado.'
        break
      case 502:
      case 503:
      case 504:
        resultado.mensagem = 'Servidor indisponível no momento. A ordem não foi enviada; tente novamente em instantes.'
        break
      default:
        resultado.mensagem = status >= 500
          ? 'Erro interno no servidor. Tente novamente em instantes.'
          : data?.msgUsuario || 'Não foi possível enviar a ordem. Tente novamente.'
    }

    return resultado
  },
}

export default ordemService
