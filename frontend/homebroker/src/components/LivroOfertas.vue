<script setup>
import mercadoTempoReal from '@/services/mercadoTempoReal'
import { computed, watch, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { useLivroOfertasStore } from '@/stores/livroOfertasStore'

const props = defineProps({
  ativo: { type: Object, default: null },
})

const emit = defineEmits(['selecionar-preco'])

const router = useRouter()
const livroStore = useLivroOfertasStore()

const livro = computed(() => livroStore.livro)
const compras = computed(() => livro.value.compras)
const vendas = computed(() => livro.value.vendas)
const vazio = computed(() => !compras.value.length && !vendas.value.length)
const negociacoes = computed(() => livroStore.negociacoes)

const maiorQuantidade = computed(() =>
  Math.max(1, ...compras.value.map((o) => o.quantidade), ...vendas.value.map((o) => o.quantidade))
)

function larguraProfundidade(oferta) {
  return `${(oferta.quantidade / maiorQuantidade.value) * 100}%`
}

function formatarMoeda(valor) {
  if (valor === null || valor === undefined) return '—'
  return Number(valor).toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' })
}

function formatarHora(data) {
  if (!data) return '—'
  return new Date(data).toLocaleTimeString('pt-BR')
}

function direcaoNegocio(i) {
  const proximo = negociacoes.value[i + 1]
  if (!proximo) return ''
  if (negociacoes.value[i].preco > proximo.preco) return 'negocio--alta'
  if (negociacoes.value[i].preco < proximo.preco) return 'negocio--baixa'
  return ''
}

function selecionarOferta(oferta, lado) {
  emit('selecionar-preco', {
    preco: oferta.preco,
    tipo: lado === 'VENDA' ? 'COMPRA' : 'VENDA',
  })
}

watch(
  () => props.ativo?.id ?? props.ativo?.ticker,
  () => {
    if (props.ativo) livroStore.carregar(props.ativo.id)
  },
  { immediate: true }
)

watch(
  () => livroStore.sessaoExpirada,
  (expirada) => {
    if (expirada) setTimeout(() => router.push({ name: 'login' }), 2500)
  }
)

onMounted(() => {
  livroStore.conectarTempoReal()
})

onUnmounted(() => {
  livroStore.desconectarTempoReal()
})
</script>

<template>
  <section id="livro-ofertas" class="livro" aria-label="Livro de ofertas">
    <div class="livro-header">
      <h2 class="livro-title">
        <svg width="15" height="15" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
          <path stroke-linecap="round" stroke-linejoin="round" d="M12 6.253v13m0-13C10.832 5.477 9.246 5 7.5 5S4.168 5.477 3 6.253v13C4.168 18.477 5.754 18 7.5 18s3.332.477 4.5 1.253m0-13C13.168 5.477 14.754 5 16.5 5c1.747 0 3.332.477 4.5 1.253v13C19.832 18.477 18.247 18 16.5 18c-1.746 0-3.332.477-4.5 1.253" />
        </svg>
        Livro de Ofertas
        <span v-if="ativo" class="livro-ticker">{{ ativo.ticker }}</span>
      </h2>
      <div class="livro-status">
        <span
          class="livro-live"
          :class="livroStore.tempoReal ? 'livro-live--on' : 'livro-live--off'"
          :title="!mercadoTempoReal.naSala.value ? 'Você saiu da sala do mercado' : livroStore.tempoReal ? 'Atualizando em tempo real' : 'Tempo real desconectado, reconectando'"
        >
          <span class="livro-live__dot"></span>
          {{ !mercadoTempoReal.naSala.value ? 'Fora da sala' : livroStore.tempoReal ? 'Ao vivo' : 'Reconectando' }}
        </span>
        <span class="livro-hora">{{ formatarHora(livroStore.atualizadoEm) }}</span>
        <button
          type="button"
          class="livro-refresh"
          :disabled="!ativo || livroStore.loading"
          title="Atualizar livro de ofertas"
          @click="livroStore.recarregar()"
        >
          <svg width="13" height="13" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2" :class="{ 'livro-refresh--spin': livroStore.loading }">
            <path stroke-linecap="round" stroke-linejoin="round" d="M4 4v5h.582m15.356 2A8.001 8.001 0 004.582 9m0 0H9m11 11v-5h-.581m0 0a8.003 8.003 0 01-15.357-2m15.357 2H15" />
          </svg>
        </button>
      </div>
    </div>

    <div class="livro-resumo">
      <div class="resumo-item">
        <span class="resumo-label">Melhor compra</span>
        <span class="resumo-valor resumo-valor--compra">{{ formatarMoeda(livro.bestBid) }}</span>
      </div>
      <div class="resumo-item">
        <span class="resumo-label">Spread</span>
        <span class="resumo-valor">{{ formatarMoeda(livro.spread) }}</span>
      </div>
      <div class="resumo-item">
        <span class="resumo-label">Melhor venda</span>
        <span class="resumo-valor resumo-valor--venda">{{ formatarMoeda(livro.bestAsk) }}</span>
      </div>
    </div>

    <div v-if="!ativo" class="livro-msg">Selecione um ativo para ver as ofertas.</div>

    <div v-else-if="livroStore.loading && vazio" class="livro-msg">
      <div class="spinner"></div>
      <span>Carregando ofertas...</span>
    </div>

    <div v-else-if="livroStore.error" class="livro-msg livro-msg--erro">
      <span>{{ livroStore.error }}</span>
      <button v-if="!livroStore.sessaoExpirada" type="button" class="btn-retry" @click="livroStore.recarregar()">Tentar novamente</button>
    </div>

    <div v-else class="livro-lados">
      <div class="livro-lado">
        <div class="lado-header lado-header--compra">
          <span>Compra</span>
          <span>{{ compras.length }} {{ compras.length === 1 ? 'oferta' : 'ofertas' }}</span>
        </div>
        <div class="lado-colunas">
          <span>Qtd.</span>
          <span>Preço</span>
        </div>
        <ul class="lado-lista">
          <li
            v-for="(oferta, i) in compras"
            :key="oferta.id"
            class="oferta oferta--compra"
            :class="{ 'oferta--melhor': i === 0 }"
            title="Usar este preço para vender"
            @click="selecionarOferta(oferta, 'COMPRA')"
          >
            <span class="oferta__barra" :style="{ width: larguraProfundidade(oferta) }"></span>
            <span class="oferta__qtd">{{ oferta.quantidade }}</span>
            <span class="oferta__preco">{{ formatarMoeda(oferta.preco) }}</span>
          </li>
          <li v-if="!compras.length" class="lado-vazio">Sem ofertas de compra</li>
        </ul>
      </div>

      <div class="livro-lado">
        <div class="lado-header lado-header--venda">
          <span>Venda</span>
          <span>{{ vendas.length }} {{ vendas.length === 1 ? 'oferta' : 'ofertas' }}</span>
        </div>
        <div class="lado-colunas">
          <span>Preço</span>
          <span>Qtd.</span>
        </div>
        <ul class="lado-lista">
          <li
            v-for="(oferta, i) in vendas"
            :key="oferta.id"
            class="oferta oferta--venda"
            :class="{ 'oferta--melhor': i === 0 }"
            title="Usar este preço para comprar"
            @click="selecionarOferta(oferta, 'VENDA')"
          >
            <span class="oferta__barra" :style="{ width: larguraProfundidade(oferta) }"></span>
            <span class="oferta__preco">{{ formatarMoeda(oferta.preco) }}</span>
            <span class="oferta__qtd">{{ oferta.quantidade }}</span>
          </li>
          <li v-if="!vendas.length" class="lado-vazio">Sem ofertas de venda</li>
        </ul>
      </div>
    </div>

    <div v-if="ativo && !livroStore.error" class="negocios">
      <div class="negocios-header">
        <span>Últimos negócios</span>
        <span>{{ negociacoes.length }} {{ negociacoes.length === 1 ? 'negócio' : 'negócios' }}</span>
      </div>
      <div class="negocios-colunas">
        <span>Horário</span>
        <span>Qtd.</span>
        <span>Preço</span>
      </div>
      <ul class="negocios-lista">
        <li v-for="(negocio, i) in negociacoes" :key="negocio.id" class="negocio" :class="direcaoNegocio(i)">
          <span class="negocio__hora">{{ formatarHora(negocio.executadaEm) }}</span>
          <span class="negocio__qtd">{{ negocio.quantidade }}</span>
          <span class="negocio__preco">{{ formatarMoeda(negocio.preco) }}</span>
        </li>
        <li v-if="!negociacoes.length" class="lado-vazio">Nenhum negócio executado neste ativo</li>
      </ul>
    </div>
  </section>
</template>

<style scoped>
.livro {
  display: flex;
  flex-direction: column;
  border-top: 1px solid rgba(148,163,184,0.07);
  min-height: 0;
  flex-shrink: 0;
}

.livro-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 20px 10px;
  border-bottom: 1px solid rgba(148,163,184,0.07);
}

.livro-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 0.7rem;
  font-weight: 700;
  color: var(--text-muted);
  text-transform: uppercase;
  letter-spacing: 0.08em;
}

.livro-ticker {
  padding: 2px 6px;
  border-radius: 4px;
  background: rgba(148,163,184,0.08);
  color: var(--text-secondary);
  letter-spacing: 0.03em;
}

.livro-status {
  display: flex;
  align-items: center;
  gap: 10px;
}

.livro-live {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 0.65rem;
  font-weight: 600;
}

.livro-live__dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
}

.livro-live--on { color: #34d399; }
.livro-live--on .livro-live__dot {
  background: #10b981;
  box-shadow: 0 0 6px rgba(16,185,129,0.8);
}

.livro-live--off { color: #fbbf24; }
.livro-live--off .livro-live__dot { background: #f59e0b; }

.livro-hora {
  font-size: 0.65rem;
  color: var(--text-muted);
  font-variant-numeric: tabular-nums;
}

.livro-refresh {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 6px;
  border: 1px solid rgba(148,163,184,0.12);
  background: transparent;
  color: var(--text-muted);
  cursor: pointer;
  transition: var(--transition-fast);
}

.livro-refresh:hover:not(:disabled) {
  color: var(--text-primary);
  border-color: rgba(148,163,184,0.3);
}

.livro-refresh:disabled { opacity: 0.5; cursor: not-allowed; }

.livro-refresh--spin { animation: spin 0.7s linear infinite; }

.livro-resumo {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 1px;
  background: rgba(148,163,184,0.07);
  border-bottom: 1px solid rgba(148,163,184,0.07);
}

.resumo-item {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 8px 16px;
  background: var(--bg-primary);
}

.resumo-label {
  font-size: 0.65rem;
  color: var(--text-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.resumo-valor {
  font-size: 0.8rem;
  font-weight: 700;
  color: var(--text-primary);
}

.resumo-valor--compra { color: #34d399; }
.resumo-valor--venda { color: #f87171; }

.livro-msg {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 28px 16px;
  color: var(--text-muted);
  font-size: 0.8rem;
  text-align: center;
}

.livro-msg--erro { color: #f87171; }

.btn-retry {
  padding: 0;
  background: none;
  border: none;
  color: #22d3ee;
  font: inherit;
  text-decoration: underline;
  cursor: pointer;
}

.livro-lados {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 1px;
  background: rgba(148,163,184,0.07);
}

.livro-lado {
  display: flex;
  flex-direction: column;
  background: var(--bg-primary);
  min-width: 0;
}

.lado-header {
  display: flex;
  justify-content: space-between;
  padding: 8px 16px 4px;
  font-size: 0.7rem;
  font-weight: 700;
}

.lado-header span:last-child {
  font-weight: 500;
  color: var(--text-muted);
}

.lado-header--compra span:first-child { color: #34d399; }
.lado-header--venda span:first-child { color: #f87171; }

.lado-colunas {
  display: flex;
  justify-content: space-between;
  padding: 2px 16px 6px;
  font-size: 0.6rem;
  color: var(--text-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.lado-lista {
  list-style: none;
  max-height: 180px;
  overflow-y: auto;
  padding-bottom: 6px;
}

.lado-lista::-webkit-scrollbar { width: 4px; }
.lado-lista::-webkit-scrollbar-track { background: transparent; }
.lado-lista::-webkit-scrollbar-thumb { background: rgba(148,163,184,0.15); border-radius: 4px; }

.oferta {
  position: relative;
  display: flex;
  justify-content: space-between;
  padding: 4px 16px;
  font-size: 0.75rem;
  font-variant-numeric: tabular-nums;
  cursor: pointer;
  transition: background var(--transition-fast);
}

.oferta:hover { background: rgba(148,163,184,0.06); }

.oferta__barra {
  position: absolute;
  top: 1px;
  bottom: 1px;
  pointer-events: none;
  transition: width var(--transition-smooth);
}

.oferta--compra .oferta__barra {
  right: 0;
  background: rgba(16,185,129,0.1);
}

.oferta--venda .oferta__barra {
  left: 0;
  background: rgba(239,68,68,0.1);
}

.oferta__qtd,
.oferta__preco {
  position: relative;
}

.oferta__qtd { color: var(--text-secondary); }

.oferta--compra .oferta__preco { color: #34d399; font-weight: 600; }
.oferta--venda .oferta__preco { color: #f87171; font-weight: 600; }

.oferta--melhor .oferta__preco { font-weight: 800; }

.lado-vazio {
  padding: 14px 16px;
  font-size: 0.72rem;
  color: var(--text-muted);
  text-align: center;
}

.spinner {
  width: 24px;
  height: 24px;
  border: 2px solid rgba(148,163,184,0.1);
  border-top-color: var(--accent-primary);
  border-radius: 50%;
  animation: spin 0.7s linear infinite;
}

@keyframes spin { to { transform: rotate(360deg); } }

.negocios {
  border-top: 1px solid rgba(148,163,184,0.07);
  background: var(--bg-primary);
}

.negocios-header {
  display: flex;
  justify-content: space-between;
  padding: 8px 20px 4px;
  font-size: 0.7rem;
  font-weight: 700;
  color: var(--text-secondary);
}

.negocios-header span:last-child {
  font-weight: 500;
  color: var(--text-muted);
}

.negocios-colunas,
.negocio {
  display: grid;
  grid-template-columns: 1fr 1fr 1fr;
  padding: 3px 20px;
}

.negocios-colunas {
  padding-bottom: 6px;
  font-size: 0.6rem;
  color: var(--text-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.negocios-colunas span:not(:first-child),
.negocio span:not(:first-child) {
  text-align: right;
}

.negocios-lista {
  list-style: none;
  max-height: 140px;
  overflow-y: auto;
  padding-bottom: 6px;
}

.negocios-lista::-webkit-scrollbar { width: 4px; }
.negocios-lista::-webkit-scrollbar-track { background: transparent; }
.negocios-lista::-webkit-scrollbar-thumb { background: rgba(148,163,184,0.15); border-radius: 4px; }

.negocio {
  font-size: 0.72rem;
  font-variant-numeric: tabular-nums;
}

.negocio__hora { color: var(--text-muted); }
.negocio__qtd { color: var(--text-secondary); }
.negocio__preco { color: var(--text-primary); font-weight: 600; }
.negocio--alta .negocio__preco { color: #34d399; }
.negocio--baixa .negocio__preco { color: #f87171; }

@media (max-width: 860px) {
  .livro-lados { grid-template-columns: 1fr; }
}
</style>
