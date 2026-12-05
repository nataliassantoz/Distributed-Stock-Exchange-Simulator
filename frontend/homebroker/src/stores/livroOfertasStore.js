import { defineStore } from 'pinia'
import { ref } from 'vue'
import livroOfertasService from '@/services/livroOfertasService'
import { useAuthStore } from '@/stores/authStore'

const LIVRO_VAZIO = { ativoId: null, compras: [], vendas: [], bestBid: null, bestAsk: null, spread: null }
const RECONEXAO_MAX_MS = 15000

export const useLivroOfertasStore = defineStore('livroOfertas', () => {
  const livro = ref({ ...LIVRO_VAZIO })
  const ativoId = ref(null)
  const loading = ref(false)
  const error = ref(null)
  const sessaoExpirada = ref(false)
  const atualizadoEm = ref(null)
  const tempoReal = ref(false)

  let socket = null
  let tentativasReconexao = 0
  let timerReconexao = null
  let encerrarTempoReal = false

  async function carregar(id, { silencioso = false } = {}) {
    if (!id) {
      ativoId.value = null
      livro.value = { ...LIVRO_VAZIO }
      error.value = 'Não foi possível identificar este ativo no servidor.'
      return
    }

    if (ativoId.value !== id) {
      livro.value = { ...LIVRO_VAZIO }
    }
    ativoId.value = id
    if (!silencioso) loading.value = true
    error.value = null

    try {
      const resultado = await livroOfertasService.consultar(id)
      if (ativoId.value !== id) return
      livro.value = resultado
      atualizadoEm.value = new Date()
    } catch (err) {
      if (ativoId.value !== id) return
      const info = livroOfertasService.interpretarErro(err)
      error.value = info.mensagem
      if (info.sessaoExpirada) {
        sessaoExpirada.value = true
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

  function urlTempoReal() {
    const protocolo = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
    return `${protocolo}//${window.location.host}/ws/mercado`
  }

  function conectarTempoReal() {
    encerrarTempoReal = false
    if (socket && socket.readyState <= WebSocket.OPEN) return

    const conexao = new WebSocket(urlTempoReal())
    socket = conexao

    conexao.onopen = () => {
      tempoReal.value = true
      tentativasReconexao = 0
      if (ativoId.value) carregar(ativoId.value, { silencioso: true })
    }

    conexao.onmessage = (evento) => {
      let mensagem
      try {
        mensagem = JSON.parse(evento.data)
      } catch {
        return
      }
      if (mensagem?.tipo === 'MERCADO_ATUALIZADO' && Number(mensagem.ativoId) === Number(ativoId.value)) {
        carregar(ativoId.value, { silencioso: true })
      }
    }

    conexao.onclose = () => {
      if (socket !== conexao) return
      tempoReal.value = false
      socket = null
      if (encerrarTempoReal || sessaoExpirada.value) return
      const espera = Math.min(1000 * 2 ** tentativasReconexao, RECONEXAO_MAX_MS)
      tentativasReconexao += 1
      timerReconexao = setTimeout(conectarTempoReal, espera)
    }
  }

  function desconectarTempoReal() {
    encerrarTempoReal = true
    clearTimeout(timerReconexao)
    timerReconexao = null
    tentativasReconexao = 0
    if (socket) {
      socket.close()
      socket = null
    }
    tempoReal.value = false
  }

  return {
    livro,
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
