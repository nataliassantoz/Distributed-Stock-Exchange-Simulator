import { defineStore } from 'pinia'
import { ref } from 'vue'
import mercadoTempoReal from '@/services/mercadoTempoReal'
import { useCarteiraStore } from '@/stores/carteiraStore'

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

export function mensagemDoEventoEconomico(evento) {
  const variacao = Number(evento.variacaoPercentual).toLocaleString('pt-BR', { maximumFractionDigits: 2 })
  return {
    titulo: 'Evento econômico',
    texto: `${evento.descricao}. A referência de ${evento.codigoAtivo} caiu ${variacao}%, para ${formatarMoeda(evento.precoReferencia)}.`,
    tipo: 'evento',
  }
}

export const useNotificacoesStore = defineStore('notificacoes', () => {
  const notificacoes = ref([])
  const sessaoExpirada = ref(false)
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
    timers.set(id, setTimeout(() => remover(id), DURACAO_MS))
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
    } else if (evento.tipo === 'EVENTO_ECONOMICO') {
      adicionar(mensagemDoEventoEconomico(evento))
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
  }

  return { notificacoes, sessaoExpirada, remover, iniciar, parar }
})
