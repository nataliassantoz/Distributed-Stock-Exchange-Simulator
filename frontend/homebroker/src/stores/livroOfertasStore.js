import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import livroOfertasService from '@/services/livroOfertasService'
import negociacaoService from '@/services/negociacaoService'
import mercadoTempoReal from '@/services/mercadoTempoReal'
import { useAuthStore } from '@/stores/authStore'

const LIVRO_VAZIO = { ativoId: null, compras: [], vendas: [], bestBid: null, bestAsk: null, spread: null }

export const useLivroOfertasStore = defineStore('livroOfertas', () => {
  const livro = ref({ ...LIVRO_VAZIO })
  const negociacoes = ref([])
  const ativoId = ref(null)
  const loading = ref(false)
  const error = ref(null)
  const sessaoExpirada = ref(false)
  const atualizadoEm = ref(null)
  const tempoReal = computed(() => mercadoTempoReal.conectado.value)

  let cancelarInscricao = null

  async function carregar(id, { silencioso = false } = {}) {
    if (!id) {
      ativoId.value = null
      livro.value = { ...LIVRO_VAZIO }
      negociacoes.value = []
      error.value = 'Não foi possível identificar este ativo no servidor.'
      return
    }

    if (ativoId.value !== id) {
      livro.value = { ...LIVRO_VAZIO }
      negociacoes.value = []
    }
    ativoId.value = id
    if (!silencioso) loading.value = true
    error.value = null

    try {
      const [resultado, ultimas] = await Promise.all([
        livroOfertasService.consultar(id),
        negociacaoService.listarDoAtivo(id),
      ])
      if (ativoId.value !== id) return
      livro.value = resultado
      negociacoes.value = ultimas
      atualizadoEm.value = new Date()
    } catch (err) {
      if (ativoId.value !== id) return
      const info = livroOfertasService.interpretarErro(err)
      error.value = info.mensagem
      if (info.sessaoExpirada) {
        sessaoExpirada.value = true
        desconectarTempoReal()
        useAuthStore().logout()
      }
      console.error('[LivroOfertasStore] Erro ao carregar livro de ofertas:', err?.message)
    } finally {
      if (ativoId.value === id) loading.value = false
    }
  }

  function recarregar() {
    return carregar(ativoId.value)
  }

  function tratarEvento(evento) {
    if (!ativoId.value) return
    const ressincronizar = evento.tipo === 'RECONECTADO' || evento.tipo === 'RESSINCRONIZAR'
    const doAtivo = evento.tipo === 'MERCADO_ATUALIZADO' && Number(evento.ativoId) === Number(ativoId.value)
    if (ressincronizar || doAtivo) {
      carregar(ativoId.value, { silencioso: true })
    }
  }

  function conectarTempoReal() {
    sessaoExpirada.value = false
    if (!cancelarInscricao) cancelarInscricao = mercadoTempoReal.inscrever(tratarEvento)
  }

  function desconectarTempoReal() {
    cancelarInscricao?.()
    cancelarInscricao = null
  }

  return {
    livro,
    negociacoes,
    ativoId,
    loading,
    error,
    sessaoExpirada,
    atualizadoEm,
    tempoReal,
    carregar,
    recarregar,
    conectarTempoReal,
    desconectarTempoReal,
  }
})
