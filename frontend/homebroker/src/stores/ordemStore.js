import { defineStore } from 'pinia'
import { ref } from 'vue'
import ordemService from '@/services/ordemService'
import { useAuthStore } from '@/stores/authStore'

export const useOrdemStore = defineStore('ordem', () => {
  const ativos = ref([])
  const ultimaOrdem = ref(null)
  const loading = ref(false)
  const loadingAtivos = ref(false)
  const erroAtivos = ref(null)
  const error = ref(null)
  const errosCampos = ref({})
  const sessaoExpirada = ref(false)

  function tratarSessaoExpirada(info) {
    if (!info.sessaoExpirada) return
    sessaoExpirada.value = true
    useAuthStore().logout()
  }

  /**
   * Carrega a lista de ativos disponíveis para negociação.
   */
  async function carregarAtivos() {
    loadingAtivos.value = true
    erroAtivos.value = null
    try {
      ativos.value = await ordemService.listarAtivos()
      if (ativos.value.length === 0) {
        erroAtivos.value = 'Nenhum ativo disponível para negociação no momento.'
      }
    } catch (err) {
      ativos.value = []
      const info = ordemService.interpretarErro(err)
      tratarSessaoExpirada(info)
      erroAtivos.value = info.sessaoExpirada
        ? info.mensagem
        : 'Não foi possível carregar os ativos. Verifique se o servidor está disponível.'
      console.error('[OrdemStore] Erro ao carregar ativos:', err?.message)
    } finally {
      loadingAtivos.value = false
    }
  }

  async function atualizarPrecos() {
    try {
      const atualizados = await ordemService.listarAtivos()
      atualizados.forEach((novo) => {
        const atual = ativos.value.find((a) => a.id === novo.id && a.ticker === novo.ticker)
        if (atual) atual.precoAtual = novo.precoAtual
      })
    } catch (err) {
      console.warn('[OrdemStore] Não foi possível atualizar os preços:', err?.message)
    }
  }

  function aplicarPreco(evento) {
    const preco = Number(evento.precoAtual)
    const ativo = ativos.value.find((a) => Number(a.id) === Number(evento.ativoId))
    if (!ativo || !Number.isFinite(preco) || evento.precoAtual == null) return false
    ativo.precoAtual = preco
    return true
  }

  let envioPendente = null

  function assinaturaDaOrdem(payload) {
    return [payload.ativo, payload.tipo, Number(payload.quantidade), Number(payload.preco).toFixed(2)].join('|')
  }

  function novaChaveEnvio() {
    if (globalThis.crypto?.randomUUID) return globalThis.crypto.randomUUID()
    return `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 12)}`
  }

  /**
   * Envia uma ordem de compra ou venda.
   * @param {{ ativo: number|string, ticker?: string, tipo: 'COMPRA'|'VENDA', quantidade: number, preco: number }} payload
   */
  async function enviarOrdem(payload) {
    loading.value = true
    limparUltimaOrdem()
    const assinatura = assinaturaDaOrdem(payload)
    if (envioPendente?.assinatura !== assinatura) envioPendente = { assinatura, chave: novaChaveEnvio() }
    try {
      const resultado = await ordemService.enviarOrdem(payload, envioPendente.chave)
      envioPendente = null
      ultimaOrdem.value = resultado
      return resultado
    } catch (err) {
      if (err?.response) envioPendente = null
      const info = ordemService.interpretarErro(err)
      error.value = info.mensagem
      errosCampos.value = info.errosCampos
      tratarSessaoExpirada(info)
      console.error('[OrdemStore] Erro ao enviar ordem:', err?.message)
      throw err
    } finally {
      loading.value = false
    }
  }

  function limparUltimaOrdem() {
    ultimaOrdem.value = null
    error.value = null
    errosCampos.value = {}
    sessaoExpirada.value = false
  }

  return {
    ativos,
    ultimaOrdem,
    loading,
    loadingAtivos,
    erroAtivos,
    error,
    errosCampos,
    sessaoExpirada,
    carregarAtivos,
    atualizarPrecos,
    aplicarPreco,
    enviarOrdem,
    limparUltimaOrdem,
  }
})
