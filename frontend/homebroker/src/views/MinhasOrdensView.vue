<script setup>
import { ref, computed, watch, onMounted, onUnmounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useAuthStore } from '@/stores/authStore'
import { useMinhasOrdensStore } from '@/stores/minhasOrdensStore'
import { situacaoOrdem } from '@/services/ordemService'
import RastreamentoOrdem from '@/components/RastreamentoOrdem.vue'

const router = useRouter()
const route = useRoute()
const authStore = useAuthStore()
const store = useMinhasOrdensStore()

const primeiroNome = computed(() => (authStore.nomeUsuario || 'Investidor').split(' ')[0])

const aba = ref(route.query.aba === 'negociacoes' ? 'negociacoes' : 'ordens')
const filtro = ref('TODAS')
const ordemRastreada = ref(null)

const filtros = [
  { id: 'TODAS', label: 'Todas' },
  { id: 'ABERTAS', label: 'Abertas' },
  { id: 'EXECUTADA', label: 'Executadas' },
  { id: 'CANCELADA', label: 'Canceladas' },
]

const ordensFiltradas = computed(() => {
  if (filtro.value === 'TODAS') return store.ordens
  if (filtro.value === 'ABERTAS') return store.ordensAbertas
  return store.ordens.filter((o) => o.status === filtro.value)
})

function trocarAba(nova) {
  aba.value = nova
  router.replace({ query: nova === 'negociacoes' ? { aba: 'negociacoes' } : {} })
}

function percentualExecutado(ordem) {
  return `${ordem.quantidade ? (ordem.quantidadeExecutada / ordem.quantidade) * 100 : 0}%`
}

function podeCancelar(ordem) {
  return ordem.status === 'PENDENTE' && ordem.quantidadeRestante > 0
}

function estaCancelando(id) {
  return store.cancelando.includes(id)
}

function formatarMoeda(valor) {
  return Number(valor).toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' })
}

function formatarData(iso) {
  if (!iso) return '—'
  return new Date(iso).toLocaleString('pt-BR', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit' })
}

function voltarAoMenu() {
  router.push('/menu-principal')
}

watch(
  () => store.sessaoExpirada,
  (expirada) => {
    if (expirada) setTimeout(() => router.push({ name: 'login' }), 2500)
  }
)

onMounted(() => {
  store.carregar()
  store.conectarTempoReal()
})

onUnmounted(() => {
  store.desconectarTempoReal()
})

const tickerColors = {
  PETR4: { r: 16, g: 185, b: 129 },
  VALE3: { r: 59, g: 130, b: 246 },
  ITUB4: { r: 245, g: 158, b: 11 },
  WEGE3: { r: 139, g: 92, b: 246 },
  BBAS3: { r: 236, g: 72, b: 153 },
  TEC3: { r: 59, g: 130, b: 246 },
  ENE3: { r: 245, g: 158, b: 11 },
  FIN3: { r: 139, g: 92, b: 246 },
}

const defaultColor = { r: 16, g: 185, b: 129 }

function badgeStyle(ticker) {
  const c = tickerColors[ticker] || defaultColor
  return {
    background: `rgba(${c.r},${c.g},${c.b},0.1)`,
    border: `1px solid rgba(${c.r},${c.g},${c.b},0.25)`,
    color: `rgb(${c.r},${c.g},${c.b})`,
  }
}
</script>

<template>
  <div class="ordens-page">
    <div class="ordens-bg" aria-hidden="true">
      <div class="ordens-bg__orb ordens-bg__orb--1"></div>
      <div class="ordens-bg__orb ordens-bg__orb--2"></div>
      <div class="ordens-bg__orb ordens-bg__orb--3"></div>
      <div class="grid-lines"></div>
    </div>

    <main class="ordens-main">
      <header class="ordens-header animate-fade-in-up">
        <div class="header-row">
          <div class="header-left">
            <button class="btn-voltar" @click="voltarAoMenu">
              <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <path stroke-linecap="round" stroke-linejoin="round" d="M10 19l-7-7m0 0l7-7m-7 7h18" />
              </svg>
              Voltar
            </button>
            <h1 class="page-title">
              Minhas <span class="gradient-text">Ordens</span>
            </h1>
            <p class="page-subtitle">
              Acompanhe o resultado das suas ordens no Matching Engine e as negociações executadas.
            </p>
          </div>
          <div class="header-right">
            <span class="live" :class="store.tempoReal ? 'live--on' : 'live--off'">
              <span class="live__dot"></span>
              {{ store.tempoReal ? 'Ao vivo' : 'Reconectando' }}
            </span>
            <div class="user-info">
              <div class="user-avatar">{{ primeiroNome.charAt(0).toUpperCase() }}</div>
              <span class="user-name">{{ primeiroNome }}</span>
            </div>
          </div>
        </div>
      </header>

      <div v-if="store.loading" class="state-container animate-fade-in-up delay-100">
        <div class="state-card">
          <div class="spinner"></div>
          <p class="state-text">Carregando suas ordens...</p>
        </div>
      </div>

      <div v-else-if="store.error" class="state-container animate-fade-in-up delay-100">
        <div class="state-card state-card--error">
          <div class="state-icon state-icon--error">
            <svg width="32" height="32" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.5">
              <path stroke-linecap="round" stroke-linejoin="round" d="M12 9v3.75m-9.303 3.376c-.866 1.5.217 3.374 1.948 3.374h14.71c1.73 0 2.813-1.874 1.948-3.374L13.949 3.378c-.866-1.5-3.032-1.5-3.898 0L2.697 16.126zM12 15.75h.007v.008H12v-.008z" />
            </svg>
          </div>
          <p class="state-text">{{ store.error }}</p>
          <button v-if="!store.sessaoExpirada" class="btn-retry" @click="store.carregar()">Tentar novamente</button>
        </div>
      </div>

      <section v-else class="section-ordens animate-fade-in-up delay-100">
        <div class="abas">
          <button class="aba" :class="{ 'aba--ativa': aba === 'ordens' }" @click="trocarAba('ordens')">
            Ordens
            <span class="aba__contador">{{ store.ordens.length }}</span>
          </button>
          <button class="aba" :class="{ 'aba--ativa': aba === 'negociacoes' }" @click="trocarAba('negociacoes')">
            Negociações
            <span class="aba__contador">{{ store.negociacoes.length }}</span>
          </button>
        </div>

        <transition name="fade-error">
          <div v-if="store.erroCancelamento" class="aviso-erro">{{ store.erroCancelamento }}</div>
        </transition>

        <template v-if="aba === 'ordens'">
          <div class="filtros">
            <button
              v-for="f in filtros"
              :key="f.id"
              class="filtro"
              :class="{ 'filtro--ativo': filtro === f.id }"
              @click="filtro = f.id"
            >{{ f.label }}</button>
          </div>

          <div v-if="ordensFiltradas.length === 0" class="empty-state">
            <p class="empty-title">Nenhuma ordem encontrada</p>
            <p class="empty-desc">Envie ordens pela tela de Mercado para acompanhá-las aqui.</p>
            <button class="btn-retry" @click="router.push('/mercado')">Ir para o Mercado</button>
          </div>

          <div v-else class="ativos-table-wrapper">
            <table class="ativos-table">
              <thead>
                <tr>
                  <th>Ativo</th>
                  <th>Tipo</th>
                  <th class="th-num">Preço limite</th>
                  <th>Execução</th>
                  <th>Status</th>
                  <th>Enviada em</th>
                  <th class="th-acao"></th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="ordem in ordensFiltradas" :key="ordem.id" class="ativo-row">
                  <td>
                    <div class="ativo-info">
                      <div class="ativo-badge" :style="badgeStyle(ordem.ticker)">{{ (ordem.ticker || '??').substring(0, 2) }}</div>
                      <div>
                        <span class="ativo-ticker">{{ ordem.ticker }}</span>
                        <span class="ativo-nome">#{{ ordem.id }}</span>
                      </div>
                    </div>
                  </td>
                  <td>
                    <span class="tipo" :class="ordem.tipo === 'COMPRA' ? 'tipo--compra' : 'tipo--venda'">{{ ordem.tipo === 'COMPRA' ? 'Compra' : 'Venda' }}</span>
                  </td>
                  <td class="td-num">{{ formatarMoeda(ordem.preco) }}</td>
                  <td>
                    <div class="execucao">
                      <span class="execucao__texto">{{ ordem.quantidadeExecutada }} / {{ ordem.quantidade }}</span>
                      <div class="execucao__barra"><span :style="{ width: percentualExecutado(ordem) }"></span></div>
                    </div>
                  </td>
                  <td>
                    <span class="status" :class="`status--${situacaoOrdem(ordem).classe}`">{{ situacaoOrdem(ordem).texto }}</span>
                  </td>
                  <td class="td-data">{{ formatarData(ordem.criadoEm) }}</td>
                  <td class="td-acao">
                    <button class="btn-rastrear" :aria-label="`Rastrear ordem #${ordem.id}`" @click="ordemRastreada = ordem">Rastrear</button>
                    <button
                      v-if="podeCancelar(ordem)"
                      class="btn-cancelar"
                      :disabled="estaCancelando(ordem.id)"
                      @click="store.cancelar(ordem.id)"
                    >{{ estaCancelando(ordem.id) ? 'Cancelando...' : 'Cancelar' }}</button>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </template>

        <template v-else>
          <div v-if="store.negociacoes.length === 0" class="empty-state">
            <p class="empty-title">Nenhuma negociação executada</p>
            <p class="empty-desc">Quando uma ordem sua casar com outra no livro de ofertas, o negócio aparece aqui.</p>
          </div>

          <div v-else class="ativos-table-wrapper">
            <table class="ativos-table">
              <thead>
                <tr>
                  <th>Executada em</th>
                  <th>Ativo</th>
                  <th>Lado</th>
                  <th class="th-num">Quantidade</th>
                  <th class="th-num">Preço</th>
                  <th class="th-num">Valor</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="negocio in store.negociacoes" :key="negocio.id" class="ativo-row">
                  <td class="td-data">{{ formatarData(negocio.executadaEm) }}</td>
                  <td>
                    <div class="ativo-info">
                      <div class="ativo-badge" :style="badgeStyle(negocio.ticker)">{{ (negocio.ticker || '??').substring(0, 2) }}</div>
                      <div>
                        <span class="ativo-ticker">{{ negocio.ticker }}</span>
                        <span class="ativo-nome">Ordem #{{ negocio.ordemId }}</span>
                      </div>
                    </div>
                  </td>
                  <td>
                    <span class="tipo" :class="negocio.lado === 'COMPRA' ? 'tipo--compra' : 'tipo--venda'">{{ negocio.lado === 'COMPRA' ? 'Comprou' : 'Vendeu' }}</span>
                  </td>
                  <td class="td-num">{{ negocio.quantidade }}</td>
                  <td class="td-num">{{ formatarMoeda(negocio.preco) }}</td>
                  <td class="td-num">
                    <span class="valor-total" :class="negocio.lado === 'COMPRA' ? 'valor--saida' : 'valor--entrada'">
                      {{ negocio.lado === 'COMPRA' ? '−' : '+' }} {{ formatarMoeda(negocio.valor) }}
                    </span>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </template>
      </section>
    </main>

    <RastreamentoOrdem v-if="ordemRastreada" :ordem="ordemRastreada" @fechar="ordemRastreada = null" />
  </div>
</template>

<style scoped>
.ordens-page {
  min-height: 100vh;
  background-color: var(--bg-primary);
  position: relative;
  overflow: hidden;
}

.ordens-main {
  position: relative;
  z-index: 10;
  max-width: 1100px;
  margin: 0 auto;
  padding: 88px 40px 64px;
}

.ordens-bg {
  position: fixed;
  inset: 0;
  pointer-events: none;
  z-index: 0;
}

.ordens-bg__orb {
  position: absolute;
  border-radius: 50%;
  filter: blur(100px);
}

.ordens-bg__orb--1 {
  width: 600px;
  height: 600px;
  top: -200px;
  right: -200px;
  background: radial-gradient(circle, rgba(20,184,166,0.08) 0%, transparent 70%);
  animation: pulseGlow 6s ease-in-out infinite;
}

.ordens-bg__orb--2 {
  width: 500px;
  height: 500px;
  bottom: -150px;
  left: -150px;
  background: radial-gradient(circle, rgba(6,182,212,0.06) 0%, transparent 70%);
  animation: pulseGlow 8s ease-in-out infinite reverse;
}

.ordens-bg__orb--3 {
  width: 350px;
  height: 350px;
  top: 50%;
  right: 10%;
  background: radial-gradient(circle, rgba(16,185,129,0.04) 0%, transparent 70%);
  animation: pulseGlow 10s ease-in-out infinite;
}

.grid-lines {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(148,163,184,0.03) 1px, transparent 1px),
    linear-gradient(90deg, rgba(148,163,184,0.03) 1px, transparent 1px);
  background-size: 60px 60px;
}

.ordens-header {
  margin-bottom: 40px;
}

.header-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.header-left {
  flex: 1;
  min-width: 0;
}

.btn-voltar {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 14px;
  border-radius: 9999px;
  font-size: 0.75rem;
  font-weight: 500;
  font-family: inherit;
  color: var(--text-secondary);
  background: rgba(148,163,184,0.08);
  border: 1px solid var(--border-subtle);
  cursor: pointer;
  transition: all 0.3s ease;
  margin-bottom: 16px;
}

.btn-voltar:hover {
  color: var(--text-primary);
  background: rgba(148,163,184,0.14);
  border-color: var(--border-accent);
  transform: translateX(-2px);
}

.page-title {
  font-size: 2rem;
  font-weight: 800;
  color: var(--text-primary);
  letter-spacing: -0.02em;
  line-height: 1.2;
  margin-bottom: 8px;
}

.page-subtitle {
  font-size: 1rem;
  color: var(--text-secondary);
}

.header-right {
  flex-shrink: 0;
  padding-top: 40px;
}

.user-info {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 14px 6px 6px;
  border-radius: 9999px;
  background: rgba(16,185,129,0.08);
  border: 1px solid rgba(16,185,129,0.2);
}

.user-avatar {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  background: linear-gradient(135deg, #10b981, #14b8a6);
  display: flex;
  align-items: center;
  justify-content: center;
  color: #ffffff;
  font-weight: 700;
  font-size: 0.8rem;
  flex-shrink: 0;
}

.user-name {
  font-size: 0.85rem;
  font-weight: 600;
  color: var(--text-primary);
}

.state-container {
  display: flex;
  justify-content: center;
  padding: 60px 0;
}

.state-card {
  text-align: center;
  padding: 48px;
  border-radius: 20px;
  background: var(--bg-card);
  backdrop-filter: blur(20px);
  -webkit-backdrop-filter: blur(20px);
  border: 1px solid var(--border-subtle);
  max-width: 420px;
  width: 100%;
}

.spinner {
  width: 40px;
  height: 40px;
  border: 3px solid var(--border-subtle);
  border-top-color: var(--accent-primary);
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
  margin: 0 auto 16px;
}

@keyframes spin {
  to { transform: rotate(360deg); }
}

.state-text {
  font-size: 0.95rem;
  color: var(--text-secondary);
  margin-bottom: 16px;
}

.state-icon {
  width: 64px;
  height: 64px;
  border-radius: 16px;
  display: flex;
  align-items: center;
  justify-content: center;
  margin: 0 auto 16px;
}

.state-icon--error {
  background: rgba(245,158,11,0.1);
  color: #f59e0b;
  border: 1px solid rgba(245,158,11,0.2);
}

.btn-retry {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 10px 20px;
  border-radius: 9999px;
  font-size: 0.85rem;
  font-weight: 600;
  font-family: inherit;
  color: var(--bg-primary);
  background: var(--accent-primary);
  border: none;
  cursor: pointer;
  transition: all 0.3s ease;
  box-shadow: 0 0 20px var(--accent-glow);
}

.btn-retry:hover {
  background: #0ea472;
  transform: translateY(-1px);
  box-shadow: 0 0 30px var(--accent-glow-strong);
}

.section-saldo {
  margin-bottom: 24px;
}

.section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 16px;
}

.section-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 0.875rem;
  font-weight: 600;
  color: var(--text-secondary);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.section-hint {
  font-size: 0.7rem;
  color: var(--text-muted);
}

.saldo-grid {
  display: grid;
  grid-template-columns: 1.5fr 1fr 1fr;
  gap: 20px;
}

.saldo-card {
  display: flex;
  align-items: flex-start;
  gap: 16px;
  border-radius: 16px;
  padding: 24px;
  background: var(--bg-card);
  backdrop-filter: blur(20px);
  -webkit-backdrop-filter: blur(20px);
  border: 1px solid var(--border-subtle);
  transition: all 0.3s ease;
}

.saldo-card:hover {
  transform: translateY(-2px);
}

.saldo-card--principal {
  background: linear-gradient(135deg, rgba(16,185,129,0.06) 0%, rgba(15,22,41,0.6) 100%);
}

.saldo-card--principal:hover {
  border-color: rgba(16,185,129,0.3);
  box-shadow: 0 8px 30px rgba(16,185,129,0.08);
}

.saldo-card:not(.saldo-card--principal):hover {
  border-color: var(--border-accent);
}

.saldo-card__icon {
  width: 44px;
  height: 44px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.saldo-card__icon--emerald {
  background: rgba(16,185,129,0.1);
  color: #34d399;
  border: 1px solid rgba(16,185,129,0.2);
}

.saldo-card__icon--teal {
  background: rgba(20,184,166,0.1);
  color: #2dd4bf;
  border: 1px solid rgba(20,184,166,0.2);
}

.saldo-card__icon--cyan {
  background: rgba(6,182,212,0.1);
  color: #22d3ee;
  border: 1px solid rgba(6,182,212,0.2);
}

.saldo-card__content {
  min-width: 0;
}

.saldo-card__label {
  display: block;
  font-size: 0.75rem;
  font-weight: 500;
  color: var(--text-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 6px;
}

.saldo-card__value {
  font-size: 1.15rem;
  font-weight: 700;
  color: var(--text-primary);
  margin-bottom: 4px;
}

.saldo-card__value--large {
  font-size: 1.5rem;
  background: linear-gradient(135deg, #34d399, #2dd4bf);
  -webkit-background-clip: text;
  background-clip: text;
  -webkit-text-fill-color: transparent;
}

.saldo-card__hint {
  font-size: 0.7rem;
  color: var(--text-muted);
}

.section-patrimonio {
  margin-bottom: 32px;
}

.patrimonio-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
  padding: 20px 28px;
  border-radius: 14px;
  background: var(--bg-card);
  backdrop-filter: blur(20px);
  -webkit-backdrop-filter: blur(20px);
  border: 1px solid var(--border-subtle);
}

.patrimonio-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.patrimonio-item--highlight {
  text-align: right;
}

.patrimonio-label {
  font-size: 0.7rem;
  font-weight: 500;
  color: var(--text-muted);
  text-transform: uppercase;
  letter-spacing: 0.04em;
}

.patrimonio-value {
  font-size: 1rem;
  font-weight: 700;
  color: var(--text-primary);
}

.patrimonio-value--count {
  color: #22d3ee;
}

.patrimonio-value--total {
  font-size: 1.15rem;
  background: linear-gradient(135deg, #34d399, #06b6d4);
  -webkit-background-clip: text;
  background-clip: text;
  -webkit-text-fill-color: transparent;
}

.patrimonio-divider {
  width: 1px;
  height: 36px;
  background: var(--border-subtle);
  flex-shrink: 0;
}

.section-carteira {
  margin-bottom: 48px;
}

.empty-state {
  text-align: center;
  padding: 60px 24px;
  border-radius: 16px;
  background: var(--bg-card);
  backdrop-filter: blur(20px);
  -webkit-backdrop-filter: blur(20px);
  border: 1px solid var(--border-subtle);
}

.empty-icon {
  width: 80px;
  height: 80px;
  border-radius: 20px;
  background: rgba(16,185,129,0.06);
  border: 1px solid rgba(16,185,129,0.15);
  display: flex;
  align-items: center;
  justify-content: center;
  margin: 0 auto 20px;
  color: var(--text-muted);
}

.empty-title {
  font-size: 1.1rem;
  font-weight: 700;
  color: var(--text-primary);
  margin-bottom: 8px;
}

.empty-desc {
  font-size: 0.875rem;
  color: var(--text-muted);
}

.ativos-table-wrapper {
  border-radius: 16px;
  background: var(--bg-card);
  backdrop-filter: blur(20px);
  -webkit-backdrop-filter: blur(20px);
  border: 1px solid var(--border-subtle);
  overflow: hidden;
}

.ativos-table {
  width: 100%;
  border-collapse: collapse;
}

.ativos-table thead {
  background: rgba(148,163,184,0.04);
  border-bottom: 1px solid var(--border-subtle);
}

.ativos-table th {
  padding: 14px 20px;
  font-size: 0.7rem;
  font-weight: 600;
  color: var(--text-muted);
  text-transform: uppercase;
  letter-spacing: 0.06em;
  text-align: left;
  white-space: nowrap;
}

.th-quantidade,
.th-reservado,
.th-preco,
.th-preco-atual,
.th-total {
  text-align: right;
}

.ativo-row {
  border-bottom: 1px solid rgba(148,163,184,0.06);
  transition: background 0.2s ease;
}

.ativo-row:last-child {
  border-bottom: none;
}

.ativo-row:hover {
  background: rgba(16,185,129,0.03);
}

.ativos-table td {
  padding: 16px 20px;
  font-size: 0.875rem;
  color: var(--text-primary);
  vertical-align: middle;
}

.td-quantidade,
.td-reservado,
.td-preco,
.td-preco-atual,
.td-total {
  text-align: right;
}

.td-ativo {
  min-width: 200px;
}

.ativo-info {
  display: flex;
  align-items: center;
  gap: 12px;
}

.ativo-badge {
  width: 40px;
  height: 40px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  font-size: 0.75rem;
  flex-shrink: 0;
  transition: transform 0.3s ease;
}

.ativo-row:hover .ativo-badge {
  transform: scale(1.08);
}

.ativo-ticker {
  display: block;
  font-size: 0.875rem;
  font-weight: 700;
  color: var(--text-primary);
}

.ativo-nome {
  display: block;
  font-size: 0.75rem;
  color: var(--text-muted);
}

.valor-principal {
  font-weight: 700;
  font-size: 0.95rem;
}

.valor-unidade {
  font-size: 0.7rem;
  color: var(--text-muted);
  margin-left: 4px;
}

.reservado--ativo {
  color: #f59e0b;
  font-weight: 600;
}

.reservado--zero {
  color: var(--text-muted);
}

.td-preco,
.td-preco-atual {
  font-variant-numeric: tabular-nums;
}

.valor-total {
  font-weight: 700;
  color: #34d399;
}

@media (max-width: 1024px) {
  .saldo-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .ordens-main {
    padding: 80px 24px 48px;
  }

  .header-row {
    flex-direction: column;
  }

  .header-right {
    padding-top: 0;
  }

  .page-title {
    font-size: 1.5rem;
  }

  .patrimonio-bar {
    flex-direction: column;
    align-items: flex-start;
    gap: 16px;
  }

  .patrimonio-divider {
    width: 100%;
    height: 1px;
  }

  .patrimonio-item--highlight {
    text-align: left;
  }

  .ativos-table-wrapper {
    overflow-x: auto;
  }

  .ativos-table {
    min-width: 640px;
  }
}

.section-ordens {
  margin-top: 8px;
}

.abas {
  display: flex;
  gap: 6px;
  border-bottom: 1px solid var(--border-subtle);
  margin-bottom: 16px;
}

.aba {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 16px;
  background: none;
  border: none;
  border-bottom: 2px solid transparent;
  color: var(--text-muted);
  font: inherit;
  font-size: 0.9rem;
  font-weight: 600;
  cursor: pointer;
  transition: var(--transition-fast);
}

.aba:hover { color: var(--text-primary); }

.aba--ativa {
  color: var(--text-primary);
  border-bottom-color: var(--accent-primary);
}

.aba__contador {
  padding: 1px 8px;
  border-radius: var(--radius-full);
  background: rgba(148,163,184,0.1);
  font-size: 0.72rem;
}

.filtros {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 16px;
}

.filtro {
  padding: 6px 14px;
  border-radius: var(--radius-full);
  border: 1px solid var(--border-subtle);
  background: transparent;
  color: var(--text-secondary);
  font: inherit;
  font-size: 0.8rem;
  cursor: pointer;
  transition: var(--transition-fast);
}

.filtro:hover { border-color: var(--border-accent); }

.filtro--ativo {
  color: var(--accent-primary);
  border-color: var(--border-accent);
  background: var(--accent-glow);
}

.aviso-erro {
  margin-bottom: 16px;
  padding: 10px 14px;
  border-radius: var(--radius-sm);
  border: 1px solid rgba(239,68,68,0.25);
  background: rgba(239,68,68,0.08);
  color: #f87171;
  font-size: 0.85rem;
}

.live {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 0.75rem;
  font-weight: 600;
}

.live__dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
}

.live--on { color: #34d399; }
.live--on .live__dot { background: #10b981; box-shadow: 0 0 6px rgba(16,185,129,0.8); }
.live--off { color: #fbbf24; }
.live--off .live__dot { background: #f59e0b; }

.th-num,
.td-num {
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.th-acao,
.td-acao {
  text-align: right;
  width: 1%;
  white-space: nowrap;
}

.td-data {
  color: var(--text-secondary);
  font-size: 0.82rem;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

.tipo {
  padding: 2px 10px;
  border-radius: var(--radius-full);
  font-size: 0.75rem;
  font-weight: 700;
}

.tipo--compra { color: #34d399; background: rgba(16,185,129,0.1); }
.tipo--venda { color: #f87171; background: rgba(239,68,68,0.1); }

.execucao {
  display: flex;
  flex-direction: column;
  gap: 5px;
  min-width: 90px;
}

.execucao__texto {
  font-size: 0.82rem;
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}

.execucao__barra {
  height: 4px;
  border-radius: 4px;
  background: rgba(148,163,184,0.12);
  overflow: hidden;
}

.execucao__barra span {
  display: block;
  height: 100%;
  background: var(--accent-primary);
  transition: width var(--transition-smooth);
}

.status {
  padding: 3px 10px;
  border-radius: var(--radius-full);
  font-size: 0.75rem;
  font-weight: 600;
  white-space: nowrap;
  border: 1px solid transparent;
}

.status--pendente { color: #fbbf24; background: rgba(245,158,11,0.1); border-color: rgba(245,158,11,0.25); }
.status--parcial { color: #22d3ee; background: rgba(6,182,212,0.1); border-color: rgba(6,182,212,0.25); }
.status--executada { color: #34d399; background: rgba(16,185,129,0.1); border-color: rgba(16,185,129,0.25); }
.status--cancelada { color: var(--text-muted); background: rgba(148,163,184,0.08); border-color: rgba(148,163,184,0.2); }

.btn-cancelar {
  padding: 6px 12px;
  border-radius: var(--radius-sm);
  border: 1px solid rgba(239,68,68,0.3);
  background: transparent;
  color: #f87171;
  font: inherit;
  font-size: 0.78rem;
  font-weight: 600;
  cursor: pointer;
  transition: var(--transition-fast);
}

.btn-cancelar:hover:not(:disabled) { background: rgba(239,68,68,0.1); }

.td-acao { white-space: nowrap; }

.btn-rastrear {
  padding: 6px 12px;
  margin-right: 6px;
  border-radius: var(--radius-sm);
  border: 1px solid rgba(14,165,233,0.3);
  background: transparent;
  color: #38bdf8;
  font: inherit;
  font-size: 0.78rem;
  font-weight: 600;
  cursor: pointer;
  transition: var(--transition-fast);
}

.btn-rastrear:hover { background: rgba(14,165,233,0.1); }
.btn-cancelar:disabled { opacity: 0.6; cursor: not-allowed; }

.header-right {
  display: flex;
  align-items: center;
  gap: 16px;
}

.valor--entrada { color: #34d399; }
.valor--saida { color: #f87171; }

.fade-error-enter-active,
.fade-error-leave-active { transition: all 0.2s ease; }
.fade-error-enter-from,
.fade-error-leave-to { opacity: 0; transform: translateY(-4px); }
</style>
