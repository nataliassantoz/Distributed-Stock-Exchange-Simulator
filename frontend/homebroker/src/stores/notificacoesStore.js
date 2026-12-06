import { defineStore } from 'pinia'
import { ref } from 'vue'
import mercadoTempoReal from '@/services/mercadoTempoReal'
import conexaoService from '@/services/conexaoService'
import { useCarteiraStore } from '@/stores/carteiraStore'
import { useOrdemStore } from '@/stores/ordemStore'
import { useAuthStore } from '@/stores/authStore'

const DURACAO_MS = 7000
const MAXIMO_VISIVEIS = 4

function formatarMoeda(valor) {
  return Number(valor).toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' })
}

export function mensagemDaOrdem(evento) {
  const lado = evento.lado === 'VENDA' ? 'venda' : 'compra'
  const ativo = evento.codigoAtivo ?? 'ativo'
  const executadaAgora = Number(evento.quantidadeExecutadaAgora ?? 0)

  if (evento.status === 'CANCELADA') {
    return {
      titulo: 'Ordem cancelada',
      texto: `Sua ordem de ${lado} de ${ativo} foi cancelada e a reserva liberada.`,
      tipo: 'cancelada',
    }
  }
  if (executadaAgora <= 0) return null

  const preco = evento.precoExecucao != null ? ` a ${formatarMoeda(evento.precoExecucao)}` : ''
  if (evento.status === 'EXECUTADA') {
    return {
      titulo: 'Ordem executada',
      texto: `${lado === 'compra' ? 'Compra' : 'Venda'} de ${executadaAgora} ${ativo}${preco}. Ordem concluída.`,
      tipo: lado,
    }
  }
  return {
    titulo: 'Execução parcial',
    texto: `${lado === 'compra' ? 'Compra' : 'Venda'} de ${executadaAgora} ${ativo}${preco}. Restam ${evento.quantidadeRestante} no livro.`,
    tipo: lado,
  }
}

export function mensagemDaRecusa(evento, codigoAtivo) {
  const lado = evento.lado === 'VENDA' ? 'venda' : 'compra'
  const ativo = codigoAtivo ?? `ativo ${evento.ativoId}`
  const quantidade = Number(evento.quantidade)
  const preco = evento.preco != null ? ` a ${formatarMoeda(evento.preco)}` : ''
  return {
    titulo: 'Ordem recusada',
    texto: `Sua ordem de ${lado} de ${quantidade} ${ativo}${preco} foi recusada: ${evento.motivo ?? 'operação não permitida'}.`,
    tipo: 'recusada',
    duracao: 9000,
  }
}

const SAIDAS_POR_FALHA = ['QUEDA_DE_REDE', 'SEM_RESPOSTA', 'ERRO', 'SESSAO_INVALIDA']

export function mensagemDaSala(evento) {
  const presentes = `${evento.presentes} ${Number(evento.presentes) === 1 ? 'investidor' : 'investidores'} na sala`
  if (evento.evento === 'ENTRADA') {
    return { titulo: 'Entrou na sala', texto: `${evento.nome} entrou na sala do mercado. ${presentes}.`, tipo: 'sala', duracao: 5000 }
  }
  const como = SAIDAS_POR_FALHA.includes(evento.motivo) ? 'perdeu a conexão e saiu' : 'saiu'
  return { titulo: 'Saiu da sala', texto: `${evento.nome} ${como} da sala do mercado. ${presentes}.`, tipo: 'sala', duracao: 5000 }
}

export function mensagemDoEventoEconomico(evento) {
  const variacao = Number(evento.variacaoPercentual).toLocaleString('pt-BR', { maximumFractionDigits: 2 })
  return {
    titulo: 'Evento econômico',
    texto: `${evento.descricao}. A referência de ${evento.codigoAtivo} caiu ${variacao}%, para ${formatarMoeda(evento.precoReferencia)}.`,
    tipo: 'evento',
  }
}

export function mensagemDaRecuperacao(estado) {
  const pendentes = estado.ordensPendentes.length
  const partes = [
    `saldo disponível de ${formatarMoeda(estado.saldo.saldoDisponivel)}`,
    `${estado.carteira.length} ${estado.carteira.length === 1 ? 'ativo' : 'ativos'} na carteira`,
    `${pendentes} ${pendentes === 1 ? 'ordem pendente' : 'ordens pendentes'}`,
  ]
  const negociadas = estado.negociacoes.reduce((total, n) => total + n.quantidade, 0)
  const offline = estado.negociacoes.length
    ? ` Enquanto você estava desconectado, ${estado.negociacoes.length} ${estado.negociacoes.length === 1 ? 'negociação foi executada' : 'negociações foram executadas'} (${negociadas} ${negociadas === 1 ? 'ação' : 'ações'}).`
    : ' Nenhuma negociação sua ocorreu enquanto você estava desconectado.'
  return {
    titulo: 'Conexão restabelecida',
    texto: `Estado recuperado: ${partes.join(', ')}.${offline}`,
    tipo: 'recuperacao',
    duracao: 12000,
  }
}

export const useNotificacoesStore = defineStore('notificacoes', () => {
  const notificacoes = ref([])
  const sessaoExpirada = ref(false)
  const ultimaRecuperacao = ref(null)
  let proximoId = 1
  let cancelarInscricao = null
  const timers = new Map()

  function remover(id) {
    clearTimeout(timers.get(id))
    timers.delete(id)
    notificacoes.value = notificacoes.value.filter((n) => n.id !== id)
  }

  function adicionar(notificacao) {
    const id = proximoId++
    notificacoes.value = [...notificacoes.value, { id, ...notificacao }].slice(-MAXIMO_VISIVEIS)
    timers.set(id, setTimeout(() => remover(id), notificacao.duracao ?? DURACAO_MS))
  }

  async function recuperarEstado() {
    try {
      const estado = await conexaoService.recuperarEstado()
      ultimaRecuperacao.value = estado
      useCarteiraStore().aplicarRecuperacao(estado)
      adicionar(mensagemDaRecuperacao(estado))
    } catch (err) {
      if (err?.response?.status === 401) sessaoExpirada.value = true
      else useCarteiraStore().atualizarSilencioso()
    }
  }

  function tratarEvento(evento) {
    const carteira = useCarteiraStore()
    if (evento.tipo === 'ORDEM_ATUALIZADA') {
      carteira.atualizarSilencioso()
      const mensagem = mensagemDaOrdem(evento)
      if (mensagem) adicionar({ ...mensagem, ordemId: evento.ordemId })
    } else if (evento.tipo === 'MERCADO_ATUALIZADO') {
      carteira.aplicarPreco(evento)
    } else if (evento.tipo === 'RESSINCRONIZAR') {
      carteira.atualizarSilencioso()
    } else if (evento.tipo === 'RECONECTADO' && evento.aposQueda) {
      recuperarEstado()
    } else if (evento.tipo === 'EVENTO_ECONOMICO') {
      adicionar(mensagemDoEventoEconomico(evento))
    } else if (evento.tipo === 'ORDEM_RECUSADA') {
      const ativo = useOrdemStore().ativos.find((a) => Number(a.id) === Number(evento.ativoId))
      adicionar(mensagemDaRecusa(evento, ativo?.ticker))
    } else if (evento.tipo === 'SALA_MERCADO') {
      if (Number(evento.investidorId) !== Number(useAuthStore().usuario?.id)) adicionar(mensagemDaSala(evento))
    } else if (evento.tipo === 'SESSAO_EXPIRADA') {
      sessaoExpirada.value = true
    }
  }

  function iniciar() {
    if (!cancelarInscricao) cancelarInscricao = mercadoTempoReal.inscrever(tratarEvento)
  }

  function parar() {
    cancelarInscricao?.()
    cancelarInscricao = null
    timers.forEach((timer) => clearTimeout(timer))
    timers.clear()
    notificacoes.value = []
    ultimaRecuperacao.value = null
  }

  return { notificacoes, sessaoExpirada, ultimaRecuperacao, remover, iniciar, parar }
})
