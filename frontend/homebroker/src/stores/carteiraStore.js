import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import carteiraService from '@/services/carteiraService'
import { useAuthStore } from '@/stores/authStore'

export const useCarteiraStore = defineStore('carteira', () => {
  const saldo = ref({
    saldoCaixa: 0,
    saldoReservado: 0,
    saldoDisponivel: 0,
  })

  const posicoes = ref([])

  const loading = ref(false)
  const error = ref(null)

  const saldoDisponivel = computed(() => saldo.value.saldoDisponivel)
  const saldoCaixa = computed(() => saldo.value.saldoCaixa)
  const saldoReservado = computed(() => saldo.value.saldoReservado)
  const totalAtivos = computed(() => posicoes.value.length)

  const patrimonioEmAtivos = computed(() =>
    posicoes.value.reduce((total, p) => total + (p.quantidade * p.precoAtual), 0)
  )

  const patrimonioTotal = computed(() => saldo.value.saldoCaixa + patrimonioEmAtivos.value)

  const posicoesComCusto = computed(() => posicoes.value.filter((p) => p.precoMedio != null && p.quantidade > 0))

  const custoTotal = computed(() =>
    posicoesComCusto.value.reduce((total, p) => total + p.quantidade * p.precoMedio, 0)
  )

  const resultadoTotal = computed(() =>
    posicoesComCusto.value.reduce((total, p) => total + p.quantidade * (p.precoAtual - p.precoMedio), 0)
  )

  const resultadoPercentual = computed(() =>
    custoTotal.value > 0 ? (resultadoTotal.value / custoTotal.value) * 100 : null
  )

  function resultadoDaPosicao(posicao) {
    if (posicao.precoMedio == null || posicao.quantidade <= 0) return null
    const valor = posicao.quantidade * (posicao.precoAtual - posicao.precoMedio)
    const percentual = posicao.precoMedio > 0 ? ((posicao.precoAtual - posicao.precoMedio) / posicao.precoMedio) * 100 : null
    return { valor, percentual }
  }

  async function carregarSaldo() {
    try {
      saldo.value = await carteiraService.obterSaldo()
    } catch (err) {
      console.warn('[CarteiraStore] Erro ao carregar saldo:', err?.message)
      throw err
    }
  }

  async function carregarCarteira() {
    try {
      posicoes.value = await carteiraService.obterCarteira()
    } catch (err) {
      posicoes.value = []
      console.warn('[CarteiraStore] Erro ao carregar carteira:', err?.message)
      throw err
    }
  }

  async function carregarTudo() {
    loading.value = true
    error.value = null
    try {
      await Promise.all([carregarSaldo(), carregarCarteira()])
    } catch (err) {
      if (err?.response?.status === 401) {
        useAuthStore().logout()
        error.value = 'Sua sessão expirou. Faça login novamente para ver sua carteira.'
      } else {
        error.value = 'Não foi possível carregar os dados da carteira. Verifique sua conexão.'
      }
    } finally {
      loading.value = false
    }
  }

  async function atualizarSilencioso() {
    const [novoSaldo, novasPosicoes] = await Promise.allSettled([
      carteiraService.obterSaldo(),
      carteiraService.obterCarteira(),
    ])
    if (novoSaldo.status === 'fulfilled') saldo.value = novoSaldo.value
    if (novasPosicoes.status === 'fulfilled') posicoes.value = novasPosicoes.value
  }

  function aplicarRecuperacao(estado) {
    saldo.value = estado.saldo
    posicoes.value = estado.carteira
  }

  function aplicarPreco(evento) {
    const preco = Number(evento.precoAtual)
    if (evento.precoAtual == null || !Number.isFinite(preco)) return
    posicoes.value
      .filter((p) => Number(p.ativoId) === Number(evento.ativoId))
      .forEach((p) => { p.precoAtual = preco })
  }

  return {
    saldo,
    posicoes,
    loading,
    error,
    saldoDisponivel,
    saldoCaixa,
    saldoReservado,
    totalAtivos,
    patrimonioEmAtivos,
    patrimonioTotal,
    custoTotal,
    resultadoTotal,
    resultadoPercentual,
    resultadoDaPosicao,
    carregarSaldo,
    carregarCarteira,
    carregarTudo,
    atualizarSilencioso,
    aplicarRecuperacao,
    aplicarPreco,
  }
})
