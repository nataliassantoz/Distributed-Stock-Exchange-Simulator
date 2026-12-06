<script setup>
import { ref, computed, watch, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { useSimulacaoStore } from '@/stores/simulacaoStore'

const router = useRouter()
const store = useSimulacaoStore()

const formulario = ref({ ativoId: '', variacaoPercentual: 15, descricao: '' })
const confirmacao = ref(null)

const ativoSelecionado = computed(() =>
  store.referencias.find((r) => Number(r.ativoId) === Number(formulario.value.ativoId)) ?? null
)

const previsao = computed(() => {
  const ativo = ativoSelecionado.value
  const variacao = Number(formulario.value.variacaoPercentual)
  if (!ativo || !variacao) return null
  return ativo.precoReferencia * (1 - variacao / 100)
})

const variacaoValida = computed(() => {
  const valor = Number(formulario.value.variacaoPercentual)
  return valor >= 1 && valor <= 50
})

const podeDisparar = computed(() => formulario.value.ativoId && variacaoValida.value && !store.disparando)

const acoes = {
  COMPRA: { texto: 'Compra', classe: 'acao--compra' },
  VENDA: { texto: 'Venda', classe: 'acao--venda' },
  CANCELAMENTO: { texto: 'Cancelamento', classe: 'acao--cancelamento' },
}

const resultados = {
  EXECUTADA: { texto: 'Executada', classe: 'resultado--executada' },
  PARCIAL: { texto: 'Parcial', classe: 'resultado--parcial' },
  PENDENTE: { texto: 'No livro', classe: 'resultado--pendente' },
  CANCELADA: { texto: 'Cancelada', classe: 'resultado--cancelada' },
  RECUSADA: { texto: 'Recusada', classe: 'resultado--recusada' },
}

function estaAlternando(id) {
  return store.alternando.includes(id)
}

async function disparar() {
  if (!podeDisparar.value) return
  confirmacao.value = null
  const evento = await store.dispararEvento(formulario.value)
  if (evento) {
    confirmacao.value = `${evento.descricao}: referência de ${evento.ticker} foi de ${formatarMoeda(evento.precoReferenciaAnterior)} para ${formatarMoeda(evento.precoReferencia)}.`
    formulario.value.descricao = ''
  }
}

function formatarMoeda(valor) {
  if (valor == null || Number.isNaN(Number(valor))) return '—'
  return Number(valor).toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' })
}

function formatarPercentual(valor) {
  const numero = Number(valor)
  return `${numero > 0 ? '+' : ''}${numero.toLocaleString('pt-BR', { minimumFractionDigits: 1, maximumFractionDigits: 1 })}%`
}

function formatarHora(iso) {
  if (!iso) return '—'
  return new Date(iso).toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit', second: '2-digit' })
}

function formatarData(iso) {
  if (!iso) return '—'
  return new Date(iso).toLocaleString('pt-BR', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' })
}

watch(
  () => store.referencias,
  (lista) => {
    if (!formulario.value.ativoId && lista.length) formulario.value.ativoId = lista[0].ativoId
  },
)

onMounted(() => {
  store.carregar()
  store.conectar()
})

onUnmounted(() => {
  store.desconectar()
})
</script>

<template>
  <div class="simulacao-page">
    <div class="simulacao-bg" aria-hidden="true">
      <div class="simulacao-bg__orb simulacao-bg__orb--1"></div>
      <div class="simulacao-bg__orb simulacao-bg__orb--2"></div>
      <div class="grid-lines"></div>
    </div>

    <main class="simulacao-main">
      <header class="simulacao-header animate-fade-in-up">
        <div>
          <button class="btn-voltar" @click="router.push('/menu-principal')">
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <path stroke-linecap="round" stroke-linejoin="round" d="M10 19l-7-7m0 0l7-7m-7 7h18" />
            </svg>
            Voltar
          </button>
          <h1 class="page-title">Agentes e <span class="gradient-text">Eventos</span></h1>
          <p class="page-subtitle">
            Participantes automatizados operando no mesmo mercado que você, e eventos econômicos que mudam o comportamento deles.
          </p>
        </div>
        <span class="live" :class="store.tempoReal ? 'live--on' : 'live--off'">
          <span class="live__dot"></span>
          {{ store.tempoReal ? 'Ao vivo' : 'Reconectando' }}
        </span>
      </header>

      <div v-if="store.loading" class="estado">
        <div class="spinner"></div>
        <p>Carregando a simulação...</p>
      </div>

      <div v-else-if="store.error" class="estado estado--erro">
        <p>{{ store.error }}</p>
        <button class="btn-secundario" @click="store.carregar()">Tentar novamente</button>
      </div>

      <template v-else>
        <transition name="fade">
          <div v-if="store.erroAcao" class="aviso aviso--erro" role="alert">{{ store.erroAcao }}</div>
        </transition>

        <section class="secao animate-fade-in-up delay-100">
          <h2 class="secao__titulo">Agentes automatizados</h2>
          <div class="agentes-grid">
            <article
              v-for="agente in store.agentes"
              :key="agente.id"
              class="agente-card"
              :class="[`agente-card--${agente.perfil.toLowerCase()}`, { 'agente-card--ativo': agente.executando }]"
            >
              <div class="agente-card__topo">
                <div>
                  <span class="perfil" :class="`perfil--${agente.perfil.toLowerCase()}`">
                    {{ agente.perfil === 'CONSERVADOR' ? 'Conservador' : 'Agressivo' }}
                  </span>
                  <h3 class="agente-card__nome">{{ agente.nome }}</h3>
                </div>
                <span class="status" :class="agente.executando ? 'status--ativo' : 'status--parado'">
                  <span class="status__dot"></span>
                  {{ agente.executando ? 'Em execução' : 'Parado' }}
                </span>
              </div>

              <p class="agente-card__estrategia">{{ agente.estrategia }}</p>

              <dl class="agente-card__dados">
                <div>
                  <dt>Saldo disponível</dt>
                  <dd>{{ formatarMoeda(agente.saldoDisponivel) }}</dd>
                </div>
                <div>
                  <dt>Ordens abertas</dt>
                  <dd>{{ agente.ordensAbertas }}</dd>
                </div>
                <div>
                  <dt>Atividades registradas</dt>
                  <dd>{{ agente.operacoes }}</dd>
                </div>
                <div>
                  <dt>Avalia o mercado a cada</dt>
                  <dd>{{ agente.intervaloSegundos }} s</dd>
                </div>
              </dl>

              <div class="agente-card__rodape">
                <span class="agente-card__ultima">Última ação: {{ formatarHora(agente.ultimaAtividadeEm) }}</span>
                <button
                  class="btn-agente"
                  :class="agente.executando ? 'btn-agente--parar' : 'btn-agente--iniciar'"
                  :disabled="estaAlternando(agente.id)"
                  @click="store.alternarAgente(agente)"
                >
                  {{ estaAlternando(agente.id) ? 'Aguarde...' : agente.executando ? 'Parar agente' : 'Iniciar agente' }}
                </button>
              </div>
            </article>
          </div>
        </section>

        <div class="duas-colunas animate-fade-in-up delay-200">
          <section class="secao painel">
            <h2 class="secao__titulo">Evento econômico</h2>
            <p class="secao__dica">
              Uma queda de preço reduz o preço de referência que os agentes usam para decidir. O preço do ativo só muda
              quando os negócios acontecem, como em qualquer ordem.
            </p>

            <form class="form-evento" @submit.prevent="disparar">
              <label class="campo">
                <span>Ativo</span>
                <select v-model="formulario.ativoId">
                  <option v-for="ativo in store.referencias" :key="ativo.ativoId" :value="ativo.ativoId">
                    {{ ativo.ticker }} — {{ ativo.nome }}
                  </option>
                </select>
              </label>
              <label class="campo">
                <span>Queda (%)</span>
                <input v-model="formulario.variacaoPercentual" type="number" min="1" max="50" step="0.5" />
                <small v-if="!variacaoValida" class="campo__erro">Informe entre 1% e 50%.</small>
              </label>
              <label class="campo campo--largo">
                <span>Descrição (opcional)</span>
                <input v-model="formulario.descricao" type="text" maxlength="150" placeholder="Ex.: Crise no setor de petróleo" />
              </label>
              <p v-if="previsao" class="form-evento__previsao">
                Referência de {{ ativoSelecionado.ticker }}: {{ formatarMoeda(ativoSelecionado.precoReferencia) }} →
                <strong>{{ formatarMoeda(previsao) }}</strong>
              </p>
              <button type="submit" class="btn-evento" :disabled="!podeDisparar">
                {{ store.disparando ? 'Disparando...' : 'Disparar queda de preço' }}
              </button>
            </form>
            <transition name="fade">
              <p v-if="confirmacao" class="aviso aviso--ok">{{ confirmacao }}</p>
            </transition>
          </section>

          <section class="secao painel">
            <h2 class="secao__titulo">Preço atual × referência dos agentes</h2>
            <table class="tabela">
              <thead>
                <tr>
                  <th>Ativo</th>
                  <th class="num">Preço atual</th>
                  <th class="num">Referência</th>
                  <th class="num">Diferença</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="ativo in store.referencias" :key="ativo.ativoId">
                  <td><strong>{{ ativo.ticker }}</strong></td>
                  <td class="num">{{ formatarMoeda(ativo.precoAtual) }}</td>
                  <td class="num">{{ formatarMoeda(ativo.precoReferencia) }}</td>
                  <td class="num" :class="ativo.diferencaPercentual < 0 ? 'negativo' : ativo.diferencaPercentual > 0 ? 'positivo' : ''">
                    {{ formatarPercentual(ativo.diferencaPercentual) }}
                  </td>
                </tr>
              </tbody>
            </table>

            <h3 class="subtitulo">Eventos disparados</h3>
            <ul v-if="store.eventos.length" class="eventos">
              <li v-for="evento in store.eventos" :key="evento.id" class="evento">
                <span class="evento__data">{{ formatarData(evento.disparadoEm) }}</span>
                <span class="evento__texto">
                  <strong>{{ evento.ticker }} −{{ evento.variacaoPercentual }}%</strong> · {{ evento.descricao }}
                </span>
                <span class="evento__precos">
                  {{ formatarMoeda(evento.precoReferenciaAnterior) }} → {{ formatarMoeda(evento.precoReferencia) }}
                </span>
              </li>
            </ul>
            <p v-else class="vazio">Nenhum evento disparado ainda.</p>
          </section>
        </div>

        <section class="secao painel animate-fade-in-up delay-300">
          <h2 class="secao__titulo">Atividade dos agentes</h2>
          <p v-if="!store.atividades.length" class="vazio">
            Nenhuma ação registrada. Inicie um agente para vê-lo operar.
          </p>
          <div v-else class="tabela-wrapper">
            <table class="tabela tabela--atividades">
              <thead>
                <tr>
                  <th>Horário</th>
                  <th>Agente</th>
                  <th>Ação</th>
                  <th>Ativo</th>
                  <th class="num">Qtd.</th>
                  <th class="num">Preço</th>
                  <th>Resultado</th>
                  <th>Motivo</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="atividade in store.atividades" :key="atividade.id">
                  <td class="mono">{{ formatarHora(atividade.criadaEm) }}</td>
                  <td>
                    <span class="perfil perfil--mini" :class="`perfil--${atividade.perfil.toLowerCase()}`">
                      {{ atividade.perfil === 'CONSERVADOR' ? 'Conservador' : 'Agressivo' }}
                    </span>
                  </td>
                  <td><span class="acao" :class="acoes[atividade.acao]?.classe">{{ acoes[atividade.acao]?.texto }}</span></td>
                  <td><strong>{{ atividade.ticker }}</strong></td>
                  <td class="num">{{ atividade.quantidade ?? '—' }}</td>
                  <td class="num">{{ formatarMoeda(atividade.preco) }}</td>
                  <td>
                    <span class="resultado" :class="resultados[atividade.resultado]?.classe">
                      {{ resultados[atividade.resultado]?.texto }}
                    </span>
                  </td>
                  <td class="motivo">{{ atividade.motivo }}</td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>
      </template>
    </main>
  </div>
</template>

<style scoped>
.simulacao-page {
  min-height: 100vh;
  background-color: var(--bg-primary);
  position: relative;
  overflow: hidden;
}

.simulacao-main {
  position: relative;
  z-index: 10;
  max-width: 1200px;
  margin: 0 auto;
  padding: 88px 40px 64px;
}

.simulacao-bg {
  position: fixed;
  inset: 0;
  pointer-events: none;
  z-index: 0;
}

.simulacao-bg__orb {
  position: absolute;
  border-radius: 50%;
  filter: blur(100px);
}

.simulacao-bg__orb--1 {
  width: 600px;
  height: 600px;
  top: -200px;
  right: -200px;
  background: radial-gradient(circle, rgba(139,92,246,0.08) 0%, transparent 70%);
}

.simulacao-bg__orb--2 {
  width: 500px;
  height: 500px;
  bottom: -150px;
  left: -150px;
  background: radial-gradient(circle, rgba(16,185,129,0.06) 0%, transparent 70%);
}

.grid-lines {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(148,163,184,0.03) 1px, transparent 1px),
    linear-gradient(90deg, rgba(148,163,184,0.03) 1px, transparent 1px);
  background-size: 60px 60px;
}

.simulacao-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 24px;
  margin-bottom: 32px;
}

.btn-voltar {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 16px;
  padding: 6px 12px;
  border-radius: 8px;
  border: 1px solid var(--border-subtle);
  background: transparent;
  color: var(--text-secondary);
  font-size: 0.85rem;
  cursor: pointer;
}

.btn-voltar:hover { color: var(--text-primary); border-color: var(--border-accent); }

.page-title {
  font-size: 2rem;
  font-weight: 800;
  color: var(--text-primary);
  letter-spacing: -0.02em;
  margin-bottom: 8px;
}

.page-subtitle {
  color: var(--text-secondary);
  max-width: 680px;
}

.live {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-top: 52px;
  padding: 4px 10px;
  border-radius: 9999px;
  font-size: 0.75rem;
  font-weight: 600;
  white-space: nowrap;
}

.live--on { color: #34d399; background: rgba(16,185,129,0.1); border: 1px solid rgba(16,185,129,0.25); }
.live--off { color: #fbbf24; background: rgba(251,191,36,0.1); border: 1px solid rgba(251,191,36,0.25); }
.live__dot { width: 6px; height: 6px; border-radius: 50%; background: currentColor; }

.estado {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding: 60px 0;
  color: var(--text-secondary);
}

.estado--erro { color: #f87171; }

.spinner {
  width: 32px;
  height: 32px;
  border: 3px solid rgba(148,163,184,0.2);
  border-top-color: #10b981;
  border-radius: 50%;
  animation: girar 0.8s linear infinite;
}

@keyframes girar { to { transform: rotate(360deg); } }

.btn-secundario {
  padding: 8px 16px;
  border-radius: 8px;
  border: 1px solid var(--border-subtle);
  background: transparent;
  color: var(--text-primary);
  cursor: pointer;
}

.aviso {
  margin-bottom: 20px;
  padding: 10px 14px;
  border-radius: 10px;
  font-size: 0.85rem;
}

.aviso--erro { background: rgba(239,68,68,0.1); border: 1px solid rgba(239,68,68,0.25); color: #f87171; }
.aviso--ok { margin: 14px 0 0; background: rgba(16,185,129,0.1); border: 1px solid rgba(16,185,129,0.25); color: #34d399; }

.secao { margin-bottom: 28px; }

.secao__titulo {
  font-size: 1.05rem;
  font-weight: 700;
  color: var(--text-primary);
  margin-bottom: 14px;
}

.secao__dica {
  font-size: 0.82rem;
  color: var(--text-secondary);
  margin: -6px 0 16px;
  line-height: 1.5;
}

.painel {
  padding: 22px;
  border-radius: 16px;
  background: var(--bg-card);
  border: 1px solid var(--border-subtle);
  backdrop-filter: blur(12px);
}

.agentes-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(320px, 1fr));
  gap: 18px;
}

.agente-card {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 22px;
  border-radius: 16px;
  background: var(--bg-card);
  border: 1px solid var(--border-subtle);
  backdrop-filter: blur(12px);
  transition: border-color 0.3s ease, box-shadow 0.3s ease;
}

.agente-card--conservador.agente-card--ativo { border-color: rgba(14,165,233,0.45); box-shadow: 0 0 24px rgba(14,165,233,0.12); }
.agente-card--agressivo.agente-card--ativo { border-color: rgba(244,63,94,0.45); box-shadow: 0 0 24px rgba(244,63,94,0.12); }

.agente-card__topo {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
}

.agente-card__nome {
  margin-top: 8px;
  font-size: 1.1rem;
  font-weight: 700;
  color: var(--text-primary);
}

.agente-card__estrategia {
  font-size: 0.82rem;
  line-height: 1.55;
  color: var(--text-secondary);
}

.agente-card__dados {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 10px 16px;
}

.agente-card__dados dt { font-size: 0.7rem; text-transform: uppercase; letter-spacing: 0.04em; color: var(--text-muted); }
.agente-card__dados dd { font-size: 0.95rem; font-weight: 600; color: var(--text-primary); }

.agente-card__rodape {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  margin-top: auto;
}

.agente-card__ultima { font-size: 0.75rem; color: var(--text-muted); }

.perfil {
  display: inline-block;
  padding: 2px 10px;
  border-radius: 9999px;
  font-size: 0.7rem;
  font-weight: 700;
  text-transform: uppercase;
  letter-spacing: 0.04em;
}

.perfil--mini { font-size: 0.65rem; padding: 2px 8px; }
.perfil--conservador { color: #38bdf8; background: rgba(14,165,233,0.12); border: 1px solid rgba(14,165,233,0.3); }
.perfil--agressivo { color: #fb7185; background: rgba(244,63,94,0.12); border: 1px solid rgba(244,63,94,0.3); }

.status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 0.75rem;
  font-weight: 600;
  white-space: nowrap;
}

.status__dot { width: 8px; height: 8px; border-radius: 50%; background: currentColor; }
.status--ativo { color: #34d399; }
.status--ativo .status__dot { animation: pulsar 1.6s ease-in-out infinite; }
.status--parado { color: var(--text-muted); }

@keyframes pulsar { 50% { opacity: 0.35; } }

.btn-agente {
  padding: 8px 16px;
  border-radius: 10px;
  font-size: 0.85rem;
  font-weight: 600;
  cursor: pointer;
  border: 1px solid transparent;
  transition: opacity 0.2s ease;
}

.btn-agente:disabled { opacity: 0.6; cursor: wait; }
.btn-agente--iniciar { background: linear-gradient(135deg, #10b981, #14b8a6); color: #fff; }
.btn-agente--parar { background: rgba(239,68,68,0.1); border-color: rgba(239,68,68,0.3); color: #f87171; }

.duas-colunas {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.2fr);
  gap: 18px;
  margin-bottom: 28px;
}

.duas-colunas .secao { margin-bottom: 0; }

.form-evento {
  display: grid;
  grid-template-columns: 1fr 140px;
  gap: 14px;
}

.campo { display: flex; flex-direction: column; gap: 6px; }
.campo--largo { grid-column: 1 / -1; }
.campo span { font-size: 0.75rem; font-weight: 600; color: var(--text-secondary); }

.campo select,
.campo input {
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid var(--border-subtle);
  background: rgba(15,23,42,0.6);
  color: var(--text-primary);
  font-size: 0.9rem;
}

.campo select:focus,
.campo input:focus { outline: none; border-color: var(--border-accent); }

.campo__erro { color: #f87171; font-size: 0.72rem; }

.form-evento__previsao {
  grid-column: 1 / -1;
  font-size: 0.85rem;
  color: var(--text-secondary);
}

.form-evento__previsao strong { color: #f87171; }

.btn-evento {
  grid-column: 1 / -1;
  padding: 11px 16px;
  border-radius: 10px;
  border: none;
  background: linear-gradient(135deg, #ef4444, #f97316);
  color: #fff;
  font-weight: 700;
  cursor: pointer;
}

.btn-evento:disabled { opacity: 0.5; cursor: not-allowed; }

.tabela-wrapper { overflow-x: auto; }

.tabela {
  width: 100%;
  border-collapse: collapse;
  font-size: 0.82rem;
}

.tabela th {
  text-align: left;
  font-size: 0.68rem;
  text-transform: uppercase;
  letter-spacing: 0.05em;
  color: var(--text-muted);
  padding: 8px 10px;
  border-bottom: 1px solid var(--border-subtle);
}

.tabela td {
  padding: 9px 10px;
  color: var(--text-primary);
  border-bottom: 1px solid rgba(148,163,184,0.06);
  vertical-align: top;
}

.tabela .num { text-align: right; white-space: nowrap; }
.tabela .mono { font-variant-numeric: tabular-nums; color: var(--text-secondary); white-space: nowrap; }
.tabela .motivo { color: var(--text-secondary); min-width: 260px; line-height: 1.4; }

.negativo { color: #f87171 !important; }
.positivo { color: #34d399 !important; }

.acao, .resultado {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 6px;
  font-size: 0.7rem;
  font-weight: 700;
  white-space: nowrap;
}

.acao--compra { color: #34d399; background: rgba(16,185,129,0.12); }
.acao--venda { color: #f87171; background: rgba(239,68,68,0.12); }
.acao--cancelamento { color: #fbbf24; background: rgba(251,191,36,0.12); }

.resultado--executada { color: #34d399; background: rgba(16,185,129,0.12); }
.resultado--parcial { color: #22d3ee; background: rgba(6,182,212,0.12); }
.resultado--pendente { color: #a78bfa; background: rgba(139,92,246,0.12); }
.resultado--cancelada { color: #94a3b8; background: rgba(148,163,184,0.12); }
.resultado--recusada { color: #f87171; background: rgba(239,68,68,0.12); }

.subtitulo {
  margin: 22px 0 10px;
  font-size: 0.85rem;
  font-weight: 700;
  color: var(--text-secondary);
}

.eventos { list-style: none; display: flex; flex-direction: column; gap: 8px; }

.evento {
  display: grid;
  grid-template-columns: auto 1fr auto;
  gap: 10px;
  align-items: center;
  padding: 8px 10px;
  border-radius: 10px;
  background: rgba(239,68,68,0.05);
  border: 1px solid rgba(239,68,68,0.15);
  font-size: 0.8rem;
}

.evento__data { color: var(--text-muted); white-space: nowrap; }
.evento__texto { color: var(--text-primary); }
.evento__precos { color: #f87171; white-space: nowrap; font-weight: 600; }

.vazio { font-size: 0.85rem; color: var(--text-muted); }

.fade-enter-active, .fade-leave-active { transition: opacity 0.25s ease; }
.fade-enter-from, .fade-leave-to { opacity: 0; }

@media (max-width: 900px) {
  .simulacao-main { padding: 80px 18px 48px; }
  .duas-colunas { grid-template-columns: 1fr; }
  .simulacao-header { flex-direction: column; }
  .live { margin-top: 0; }
}
</style>
