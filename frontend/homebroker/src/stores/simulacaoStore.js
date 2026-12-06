import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import simulacaoService from '@/services/simulacaoService'
import mercadoTempoReal from '@/services/mercadoTempoReal'
import { useAuthStore } from '@/stores/authStore'

const EVENTOS_QUE_ATUALIZAM = ['MERCADO_ATUALIZADO', 'EVENTO_ECONOMICO', 'RECONECTADO', 'RESSINCRONIZAR']
const ATUALIZACAO_PERIODICA_MS = 5000

export const useSimulacaoStore = defineStore('simulacao', () => {
  const agentes = ref([])
  const atividades = ref([])
  const eventos = ref([])
  const referencias = ref([])
  const loading = ref(false)
  const error = ref(null)
  const erroAcao = ref(null)
  const alternando = ref([])
  const disparando = ref(false)
  const tempoReal = computed(() => mercadoTempoReal.conectado.value)

  let cancelarInscricao = null
  let timerAtualizacao = null
  let atualizacaoAgendada = null

  function tratarErro(err) {
    const info = simulacaoService.interpretarErro(err)
    if (info.sessaoExpirada) {
      desconectar()
      useAuthStore().logout()
    }
    return info.mensagem
  }

  async function carregar({ silencioso = false } = {}) {
    if (!silencioso) loading.value = true
    if (!silencioso) error.value = null
    try {
      const [listaAgentes, listaAtividades, listaEventos, listaReferencias] = await Promise.all([
        simulacaoService.listarAgentes(),
        simulacaoService.listarAtividades(),
        simulacaoService.listarEventos(),
        simulacaoService.listarReferencias(),
      ])
      agentes.value = listaAgentes
      atividades.value = listaAtividades
      eventos.value = listaEventos
      referencias.value = listaReferencias
      error.value = null
    } catch (err) {
      const mensagem = tratarErro(err)
      if (!silencioso) error.value = mensagem
      console.error('[SimulacaoStore] Erro ao carregar a simulação:', err?.message)
    } finally {
      loading.value = false
    }
  }

  function agendarAtualizacao() {
    if (atualizacaoAgendada) return
    atualizacaoAgendada = setTimeout(() => {
      atualizacaoAgendada = null
      carregar({ silencioso: true })
    }, 400)
  }

  async function alternarAgente(agente) {
    erroAcao.value = null
    alternando.value = [...alternando.value, agente.id]
    try {
      const atualizado = agente.executando
        ? await simulacaoService.pararAgente(agente.id)
        : await simulacaoService.iniciarAgente(agente.id)
      agentes.value = agentes.value.map((a) => (a.id === atualizado.id ? atualizado : a))
    } catch (err) {
      erroAcao.value = tratarErro(err)
    } finally {
      alternando.value = alternando.value.filter((id) => id !== agente.id)
    }
  }

  async function dispararEvento(dados) {
    erroAcao.value = null
    disparando.value = true
    try {
      const evento = await simulacaoService.dispararEvento(dados)
      eventos.value = [evento, ...eventos.value.filter((e) => e.id !== evento.id)]
      agendarAtualizacao()
      return evento
    } catch (err) {
      erroAcao.value = tratarErro(err)
      return null
    } finally {
      disparando.value = false
    }
  }

  function conectar() {
    if (!cancelarInscricao) {
      cancelarInscricao = mercadoTempoReal.inscrever((evento) => {
        if (EVENTOS_QUE_ATUALIZAM.includes(evento.tipo)) agendarAtualizacao()
      })
    }
    if (!timerAtualizacao) timerAtualizacao = setInterval(() => carregar({ silencioso: true }), ATUALIZACAO_PERIODICA_MS)
  }

  function desconectar() {
    cancelarInscricao?.()
    cancelarInscricao = null
    clearInterval(timerAtualizacao)
    timerAtualizacao = null
    clearTimeout(atualizacaoAgendada)
    atualizacaoAgendada = null
  }

  return {
    agentes,
    atividades,
    eventos,
    referencias,
    loading,
    error,
    erroAcao,
    alternando,
    disparando,
    tempoReal,
    carregar,
    alternarAgente,
    dispararEvento,
    conectar,
    desconectar,
  }
})
