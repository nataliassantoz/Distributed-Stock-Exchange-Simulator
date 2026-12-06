import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import ordemService from '@/services/ordemService'
import negociacaoService from '@/services/negociacaoService'
import mercadoTempoReal from '@/services/mercadoTempoReal'
import { useAuthStore } from '@/stores/authStore'

const EVENTOS_DAS_ORDENS = ['ORDEM_ATUALIZADA', 'RECONECTADO', 'RESSINCRONIZAR']

export const useMinhasOrdensStore = defineStore('minhasOrdens', () => {
  const ordens = ref([])
  const negociacoes = ref([])
  const loading = ref(false)
  const error = ref(null)
  const sessaoExpirada = ref(false)
  const cancelando = ref([])
  const erroCancelamento = ref(null)
  const tempoReal = computed(() => mercadoTempoReal.conectado.value)

  const ordensAbertas = computed(() => ordens.value.filter((o) => o.status === 'PENDENTE'))

  let cancelarInscricao = null

  function tratarSessaoExpirada() {
    sessaoExpirada.value = true
    desconectarTempoReal()
    useAuthStore().logout()
  }

  async function carregar({ silencioso = false } = {}) {
    if (!silencioso) loading.value = true
    error.value = null
    try {
      const [listaOrdens, listaNegociacoes] = await Promise.all([
        ordemService.listarOrdens(),
        negociacaoService.listarMinhas(),
      ])
      ordens.value = listaOrdens
      negociacoes.value = listaNegociacoes
    } catch (err) {
      if (err?.response?.status === 401) {
        tratarSessaoExpirada()
        error.value = 'Sua sessão expirou. Faça login novamente para ver suas ordens.'
      } else {
        error.value = 'Não foi possível carregar suas ordens. Verifique se o servidor está disponível.'
      }
      console.error('[MinhasOrdensStore] Erro ao carregar ordens:', err?.message)
    } finally {
      loading.value = false
    }
  }

  async function cancelar(id) {
    erroCancelamento.value = null
    cancelando.value = [...cancelando.value, id]
    try {
      const atualizada = await ordemService.cancelarOrdem(id)
      ordens.value = ordens.value.map((o) => (o.id === id ? { ...o, ...atualizada, ticker: o.ticker } : o))
    } catch (err) {
      const info = ordemService.interpretarErro(err)
      if (info.sessaoExpirada) tratarSessaoExpirada()
      erroCancelamento.value = err?.response?.status === 409
        ? 'Esta ordem não está mais aberta. Ela pode ter sido executada agora há pouco.'
        : info.mensagem
      await carregar({ silencioso: true })
    } finally {
      cancelando.value = cancelando.value.filter((item) => item !== id)
    }
  }

  function conectarTempoReal() {
    sessaoExpirada.value = false
    if (!cancelarInscricao) {
      cancelarInscricao = mercadoTempoReal.inscrever((evento) => {
        if (EVENTOS_DAS_ORDENS.includes(evento.tipo)) carregar({ silencioso: true })
      })
    }
  }

  function desconectarTempoReal() {
    cancelarInscricao?.()
    cancelarInscricao = null
  }

  return {
    ordens,
    negociacoes,
    ordensAbertas,
    loading,
    error,
    sessaoExpirada,
    cancelando,
    erroCancelamento,
    tempoReal,
    carregar,
    cancelar,
    conectarTempoReal,
    desconectarTempoReal,
  }
})
