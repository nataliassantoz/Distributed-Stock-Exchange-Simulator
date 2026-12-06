import api from './api'

function lista(response) {
  return Array.isArray(response.data?.dados) ? response.data.dados : []
}

function paraAgente(agente) {
  return {
    id: agente.id,
    nome: agente.nome,
    perfil: agente.perfil,
    estrategia: agente.estrategia,
    executando: Boolean(agente.executando),
    intervaloSegundos: Number(agente.intervaloSegundos),
    saldoCaixa: Number(agente.saldoCaixa),
    saldoDisponivel: Number(agente.saldoDisponivel),
    ordensAbertas: Number(agente.ordensAbertas),
    operacoes: Number(agente.operacoes),
    ultimaAtividadeEm: agente.ultimaAtividadeEm,
  }
}

function paraAtividade(atividade) {
  return {
    id: atividade.id,
    agenteId: atividade.agente,
    nomeAgente: atividade.nomeAgente,
    perfil: atividade.perfil,
    ativoId: atividade.ativo,
    ticker: atividade.codigoAtivo,
    acao: atividade.acao,
    quantidade: atividade.quantidade == null ? null : Number(atividade.quantidade),
    preco: atividade.preco == null ? null : Number(atividade.preco),
    resultado: atividade.resultado,
    ordemId: atividade.ordem,
    motivo: atividade.motivo,
    criadaEm: atividade.criadaEm,
  }
}

function paraEvento(evento) {
  return {
    id: evento.id,
    ativoId: evento.ativo,
    ticker: evento.codigoAtivo,
    variacaoPercentual: Number(evento.variacaoPercentual),
    descricao: evento.descricao,
    precoReferenciaAnterior: Number(evento.precoReferenciaAnterior),
    precoReferencia: Number(evento.precoReferencia),
    precoAtual: Number(evento.precoAtual),
    disparadoEm: evento.disparadoEm,
  }
}

function paraReferencia(referencia) {
  return {
    ativoId: referencia.ativo,
    ticker: referencia.codigoAtivo,
    nome: referencia.nome,
    precoAtual: Number(referencia.precoAtual),
    precoReferencia: Number(referencia.precoReferencia),
    diferencaPercentual: Number(referencia.diferencaPercentual),
  }
}

const simulacaoService = {
  async listarAgentes() {
    return lista(await api.get('/simulacao/agentes')).map(paraAgente)
  },

  async iniciarAgente(id) {
    const response = await api.post(`/simulacao/agentes/${id}/iniciar`)
    return paraAgente(response.data?.dados)
  },

  async pararAgente(id) {
    const response = await api.post(`/simulacao/agentes/${id}/parar`)
    return paraAgente(response.data?.dados)
  },

  async listarAtividades(limite = 30) {
    return lista(await api.get('/simulacao/atividades', { params: { limite } })).map(paraAtividade)
  },

  async listarEventos() {
    return lista(await api.get('/simulacao/eventos')).map(paraEvento)
  },

  async listarReferencias() {
    return lista(await api.get('/simulacao/referencias')).map(paraReferencia)
  },

  async dispararEvento({ ativoId, variacaoPercentual, descricao }) {
    const response = await api.post('/simulacao/eventos', {
      ativo: Number(ativoId),
      variacaoPercentual: Number(variacaoPercentual),
      descricao: descricao?.trim() || null,
    })
    return paraEvento(response.data?.dados)
  },

  interpretarErro(err) {
    const status = err?.response?.status
    if (status === 401) return { mensagem: 'Sua sessão expirou. Faça login novamente.', sessaoExpirada: true }
    const dados = err?.response?.data
    const campos = dados?.erros && typeof dados.erros === 'object' ? Object.values(dados.erros)[0] : null
    return {
      mensagem: dados?.msgUsuario || campos || 'Não foi possível concluir a operação. Verifique se o servidor está disponível.',
      sessaoExpirada: false,
    }
  },
}

export default simulacaoService
