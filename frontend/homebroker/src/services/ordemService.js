import api from './api'

const CAMPOS_ORDEM = ['ativo', 'tipo', 'quantidade', 'preco']

function paraOrdem(ordem, ticker) {
  const quantidade = Number(ordem.quantidade ?? 0)
  const quantidadeRestante = Number(ordem.quantidadeRestante ?? quantidade)
  return {
    id: ordem.id,
    ativo: ordem.ativo,
    ticker: ordem.codigoAtivo || ticker,
    tipo: ordem.tipo,
    quantidade,
    quantidadeRestante,
    quantidadeExecutada: quantidade - quantidadeRestante,
    preco: Number(ordem.preco),
    status: ordem.status,
    criadoEm: ordem.dataHora,
    rastreio: ordem.rastreio ?? null,
  }
}

export function situacaoOrdem(ordem) {
  if (ordem.status === 'EXECUTADA') return { texto: 'Executada', classe: 'executada' }
  if (ordem.status === 'CANCELADA') return { texto: 'Cancelada', classe: 'cancelada' }
  if (ordem.quantidadeExecutada > 0) return { texto: 'Parcialmente executada', classe: 'parcial' }
  return { texto: 'Pendente', classe: 'pendente' }
}

function mensagemDoResultado(ordem) {
  const operacao = ordem.tipo === 'VENDA' ? 'venda' : 'compra'
  if (ordem.status === 'EXECUTADA') {
    return `Ordem de ${operacao} de ${ordem.quantidade} ${ordem.ticker} executada integralmente.`
  }
  if (ordem.quantidadeExecutada > 0) {
    return `Ordem de ${operacao} de ${ordem.ticker} executada parcialmente: ${ordem.quantidadeExecutada} de ${ordem.quantidade} ações. O restante aguarda no livro de ofertas.`
  }
  return `Ordem de ${operacao} de ${ordem.quantidade} ${ordem.ticker} registrada e aguardando execução no livro de ofertas.`
}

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
      variacaoPercentual: Number(a.variacaoPercentual ?? 0),
      volumeQuantidade: Number(a.volumeQuantidade ?? 0),
      volumeFinanceiro: Number(a.volumeFinanceiro ?? 0),
      negociacoes: Number(a.negociacoes ?? 0),
    }))
  },

  /**
   * Envia uma ordem de compra ou venda para o backend.
   * Payload esperado pelo backend (OrdemDTO.Request.Cadastro):
   * { ativo: Long, tipo: 'COMPRA'|'VENDA', quantidade: Integer, preco: BigDecimal }
   */
  async enviarOrdem(payload, chaveEnvio) {
    const requestBody = {
      ativo: Number(payload.ativo),
      tipo: payload.tipo,
      quantidade: Number(payload.quantidade),
      preco: Number(Number(payload.preco).toFixed(2)),
    }

    const headers = chaveEnvio ? { 'Idempotency-Key': chaveEnvio } : {}
    const response = await api.post('/ordens', requestBody, { baseURL: '', headers })
    const ordem = paraOrdem(response.data?.dados ?? {}, payload.ticker)
    const repetida = response.status === 200

    return {
      ...ordem,
      repetida,
      mensagem: repetida ? `${response.data?.msgUsuario ?? 'Esta ordem já havia sido registrada.'} ${mensagemDoResultado(ordem)}` : mensagemDoResultado(ordem),
    }
  },

  async listarOrdens() {
    const response = await api.get('/ordens', { baseURL: '' })
    const lista = Array.isArray(response.data?.dados) ? response.data.dados : []
    return lista.map((ordem) => paraOrdem(ordem))
  },

  async rastrear(id) {
    const response = await api.get(`/ordens/${id}/rastreamento`, { baseURL: '' })
    const dados = response.data?.dados ?? {}
    return {
      ordemId: dados.ordemId,
      rastreio: dados.rastreio,
      ticker: dados.codigoAtivo,
      tipo: dados.tipo,
      status: dados.status,
      origem: dados.origem,
      etapas: (dados.etapas ?? []).map((etapa) => ({
        momento: etapa.momento,
        etapa: etapa.etapa,
        descricao: etapa.descricao,
        correlacaoId: etapa.correlacaoId,
        detalhes: etapa.detalhes ?? {},
      })),
    }
  },

  async cancelarOrdem(id) {
    const response = await api.delete(`/ordens/${id}`, { baseURL: '' })
    return paraOrdem(response.data?.dados ?? {})
  },

  interpretarErro(err) {
    const resultado = { mensagem: '', errosCampos: {}, sessaoExpirada: false }

    if (!err?.response) {
      resultado.mensagem = err?.code === 'ECONNABORTED'
        ? 'O servidor demorou para responder e a ordem pode ter sido registrada. Você pode reenviar a mesma ordem com segurança: ela não será duplicada.'
        : 'Não foi possível confirmar o envio com o servidor. Verifique sua conexão e reenvie a mesma ordem: ela não será duplicada.'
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
