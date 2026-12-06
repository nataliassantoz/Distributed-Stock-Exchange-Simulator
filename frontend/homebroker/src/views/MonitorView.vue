<script setup>
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import monitoramentoService from '@/services/monitoramentoService'

const INTERVALO_MS = 2000
const JANELA = 60

const router = useRouter()
const resumo = ref(null)
const erro = ref('')
const pausado = ref(false)
const historico = ref([])
let temporizador = null
let anterior = null

const vazao = computed(() => historico.value.at(-1)?.ordensPorSegundo ?? 0)
const negociosPorSegundo = computed(() => historico.value.at(-1)?.negociosPorSegundo ?? 0)

const taxaRecusa = computed(() => {
  const ordens = resumo.value?.ordens
  if (!ordens?.recebidas) return 0
  return (ordens.recusadas / ordens.recebidas) * 100
})

const usoMemoria = computed(() => {
  const recursos = resumo.value?.recursos
  if (!recursos?.memoriaMaximaMb) return 0
  return Math.min(100, (recursos.memoriaUsadaMb / recursos.memoriaMaximaMb) * 100)
})

function pontos(campo) {
  const valores = historico.value.map((h) => h[campo] ?? 0)
  if (valores.length < 2) return ''
  const maximo = Math.max(1, ...valores)
  return valores
    .map((valor, i) => `${(i / (JANELA - 1)) * 300},${60 - (valor / maximo) * 56}`)
    .join(' ')
}

function maximo(campo) {
  return Math.max(0, ...historico.value.map((h) => h[campo] ?? 0))
}

async function atualizar() {
  try {
    const atual = await monitoramentoService.resumo()
    const agora = Date.now()
    if (anterior) {
      const segundos = Math.max(0.001, (agora - anterior.momento) / 1000)
      historico.value = [...historico.value, {
        ordensPorSegundo: Math.max(0, atual.ordens.recebidas - anterior.dados.ordens.recebidas) / segundos,
        negociosPorSegundo: Math.max(0, atual.negociacoes.executadas - anterior.dados.negociacoes.executadas) / segundos,
        p95: atual.envioDeOrdens.p95Ms ?? 0,
      }].slice(-JANELA)
    }
    anterior = { momento: agora, dados: atual }
    resumo.value = atual
    erro.value = ''
  } catch (e) {
    erro.value = e?.response
      ? 'Não foi possível consultar as métricas do servidor.'
      : 'Servidor indisponível. Nova tentativa em instantes.'
  }
}

function alternarPausa() {
  pausado.value = !pausado.value
  if (pausado.value) {
    clearInterval(temporizador)
  } else {
    atualizar()
    temporizador = setInterval(atualizar, INTERVALO_MS)
  }
}

function ms(valor) {
  if (valor == null) return '—'
  return `${Number(valor).toLocaleString('pt-BR', { maximumFractionDigits: 1 })} ms`
}

function numero(valor, casas = 0) {
  if (valor == null) return '—'
  return Number(valor).toLocaleString('pt-BR', { minimumFractionDigits: casas, maximumFractionDigits: casas })
}

function moeda(valor) {
  return Number(valor ?? 0).toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' })
}

function duracao(segundos) {
  const h = Math.floor(segundos / 3600)
  const m = Math.floor((segundos % 3600) / 60)
  const s = segundos % 60
  return h ? `${h} h ${m} min` : m ? `${m} min ${s} s` : `${s} s`
}

onMounted(() => {
  atualizar()
  temporizador = setInterval(atualizar, INTERVALO_MS)
})

onUnmounted(() => clearInterval(temporizador))
</script>

<template>
  <div class="monitor-page">
    <div class="monitor-bg" aria-hidden="true">
      <div class="monitor-bg__orb"></div>
      <div class="grid-lines"></div>
    </div>

    <main class="monitor-main">
      <header class="monitor-header animate-fade-in-up">
        <div>
          <button class="btn-voltar" @click="router.push('/menu-principal')">
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <path stroke-linecap="round" stroke-linejoin="round" d="M10 19l-7-7m0 0l7-7m-7 7h18" />
            </svg>
            Voltar
          </button>
          <h1 class="page-title">Monitor do <span class="gradient-text">Sistema</span></h1>
          <p class="page-subtitle">
            Métricas coletadas pelo servidor desde o último reinício. Os valores por segundo são calculados entre as atualizações, a cada 2 s.
          </p>
        </div>
        <div class="header-acoes">
          <span class="live" :class="erro ? 'live--off' : pausado ? 'live--pausa' : 'live--on'">
            <span class="live__dot"></span>
            {{ erro ? 'Sem dados' : pausado ? 'Pausado' : 'Atualizando' }}
          </span>
          <button class="btn-secundario" @click="alternarPausa">{{ pausado ? 'Retomar' : 'Pausar' }}</button>
        </div>
      </header>

      <div v-if="erro" class="aviso" role="alert">{{ erro }}</div>

      <div v-if="!resumo && !erro" class="estado">
        <div class="spinner"></div>
        <p>Carregando métricas...</p>
      </div>

      <template v-if="resumo">
        <section class="kpis">
          <article class="kpi">
            <span class="kpi__rotulo">Ordens recebidas</span>
            <strong class="kpi__valor">{{ numero(resumo.ordens.recebidas) }}</strong>
            <span class="kpi__extra">{{ numero(vazao, 1) }} ordens/s agora</span>
          </article>
          <article class="kpi">
            <span class="kpi__rotulo">Envio de ordem · p95</span>
            <strong class="kpi__valor">{{ ms(resumo.envioDeOrdens.p95Ms) }}</strong>
            <span class="kpi__extra">p50 {{ ms(resumo.envioDeOrdens.p50Ms) }} · p99 {{ ms(resumo.envioDeOrdens.p99Ms) }}</span>
          </article>
          <article class="kpi">
            <span class="kpi__rotulo">Negociações</span>
            <strong class="kpi__valor">{{ numero(resumo.negociacoes.executadas) }}</strong>
            <span class="kpi__extra">{{ moeda(resumo.negociacoes.volumeFinanceiro) }} negociados</span>
          </article>
          <article class="kpi">
            <span class="kpi__rotulo">Investidores conectados</span>
            <strong class="kpi__valor">{{ numero(resumo.tempoReal.investidoresConectados) }}</strong>
            <span class="kpi__extra">{{ numero(resumo.tempoReal.conexoesAbertas) }} conexões WebSocket</span>
          </article>
        </section>

        <section class="graficos">
          <article class="painel">
            <div class="painel__topo">
              <h2>Ordens por segundo</h2>
              <span>máx. {{ numero(maximo('ordensPorSegundo'), 1) }}</span>
            </div>
            <svg viewBox="0 0 300 60" preserveAspectRatio="none" class="grafico">
              <polyline :points="pontos('ordensPorSegundo')" class="grafico__linha grafico__linha--ordens" />
            </svg>
            <p class="painel__nota">{{ numero(negociosPorSegundo, 1) }} negociações/s na última atualização</p>
          </article>
          <article class="painel">
            <div class="painel__topo">
              <h2>Latência p95 do envio</h2>
              <span>máx. {{ ms(maximo('p95')) }}</span>
            </div>
            <svg viewBox="0 0 300 60" preserveAspectRatio="none" class="grafico">
              <polyline :points="pontos('p95')" class="grafico__linha grafico__linha--latencia" />
            </svg>
            <p class="painel__nota">Janela móvel de 5 minutos, medida dentro do servidor</p>
          </article>
        </section>

        <section class="detalhes">
          <article class="painel">
            <h2>Processamento de ordens</h2>
            <dl class="lista">
              <dt>Aceitas</dt><dd>{{ numero(resumo.ordens.aceitas) }}</dd>
              <dt>Reenvios sem duplicar</dt><dd>{{ numero(resumo.ordens.duplicadas) }}</dd>
              <dt>Recusadas pela regra de negócio</dt><dd>{{ numero(resumo.ordens.recusadas) }} <small>({{ numero(taxaRecusa, 1) }}%)</small></dd>
              <dt>Erros</dt><dd :class="{ alerta: resumo.ordens.erros > 0 }">{{ numero(resumo.ordens.erros) }}</dd>
              <dt>Cancelamentos</dt><dd>{{ numero(resumo.ordens.canceladas) }}</dd>
              <dt>Cancelamentos recusados</dt><dd>{{ numero(resumo.ordens.cancelamentosRecusados) }}</dd>
            </dl>
          </article>

          <article class="painel">
            <h2>Latência</h2>
            <table class="latencias">
              <thead>
                <tr><th></th><th>Média</th><th>p50</th><th>p95</th><th>p99</th><th>Máx.</th></tr>
              </thead>
              <tbody>
                <tr>
                  <th>Envio</th>
                  <td>{{ ms(resumo.envioDeOrdens.mediaMs) }}</td>
                  <td>{{ ms(resumo.envioDeOrdens.p50Ms) }}</td>
                  <td>{{ ms(resumo.envioDeOrdens.p95Ms) }}</td>
                  <td>{{ ms(resumo.envioDeOrdens.p99Ms) }}</td>
                  <td>{{ ms(resumo.envioDeOrdens.maximaMs) }}</td>
                </tr>
                <tr>
                  <th>Cancelamento</th>
                  <td>{{ ms(resumo.cancelamentos.mediaMs) }}</td>
                  <td>{{ ms(resumo.cancelamentos.p50Ms) }}</td>
                  <td>{{ ms(resumo.cancelamentos.p95Ms) }}</td>
                  <td>{{ ms(resumo.cancelamentos.p99Ms) }}</td>
                  <td>{{ ms(resumo.cancelamentos.maximaMs) }}</td>
                </tr>
              </tbody>
            </table>
            <p class="painel__nota">Do recebimento da ordem até a resposta, incluindo locks e Matching Engine.</p>
          </article>

          <article class="painel">
            <h2>Tempo real</h2>
            <dl class="lista">
              <dt>Conexões WebSocket</dt><dd>{{ numero(resumo.tempoReal.conexoesAbertas) }}</dd>
              <dt>Atualizações de ordens entregues</dt><dd>{{ numero(resumo.tempoReal.mensagensDeOrdens) }}</dd>
              <dt>Atualizações de mercado entregues</dt><dd>{{ numero(resumo.tempoReal.mensagensDeMercado) }}</dd>
            </dl>
          </article>

          <article class="painel">
            <h2>Segurança</h2>
            <dl class="lista">
              <dt>Acesso a recursos de outro investidor</dt><dd :class="{ alerta: resumo.seguranca.acessosNegados > 0 }">{{ numero(resumo.seguranca.acessosNegados) }}</dd>
              <dt>Campos não permitidos no corpo</dt><dd>{{ numero(resumo.seguranca.camposNaoPermitidos) }}</dd>
              <dt>Requisições sem token CSRF válido</dt><dd>{{ numero(resumo.seguranca.csrfInvalidos) }}</dd>
              <dt>Logins com senha incorreta</dt><dd>{{ numero(resumo.seguranca.loginsRecusados) }}</dd>
              <dt>Logins bloqueados</dt><dd :class="{ alerta: resumo.seguranca.loginsBloqueados > 0 }">{{ numero(resumo.seguranca.loginsBloqueados) }}</dd>
            </dl>
            <p class="painel__nota">Tentativas rejeitadas desde o último reinício. Os detalhes ficam no log <code>mercado.seguranca</code>.</p>
          </article>

          <article class="painel">
            <h2>Servidor</h2>
            <dl class="lista">
              <dt>Tempo no ar</dt><dd>{{ duracao(resumo.tempoAtivoSegundos) }}</dd>
              <dt>Memória</dt>
              <dd>
                {{ numero(resumo.recursos.memoriaUsadaMb) }} / {{ numero(resumo.recursos.memoriaMaximaMb) }} MB
                <div class="barra"><span :style="{ width: `${usoMemoria}%` }"></span></div>
              </dd>
              <dt>CPU do processo</dt><dd>{{ resumo.recursos.usoCpuProcesso == null ? '—' : `${numero(resumo.recursos.usoCpuProcesso * 100, 1)}%` }}</dd>
              <dt>Threads · núcleos</dt><dd>{{ resumo.recursos.threads }} · {{ resumo.recursos.processadores }}</dd>
              <dt>Banco: conexões ativas</dt><dd>{{ resumo.recursos.conexoesBancoAtivas ?? '—' }}</dd>
              <dt>Banco: ociosas · aguardando</dt><dd>{{ resumo.recursos.conexoesBancoOciosas ?? '—' }} · {{ resumo.recursos.conexoesBancoAguardando ?? '—' }}</dd>
            </dl>
          </article>
        </section>
      </template>
    </main>
  </div>
</template>

<style scoped>
.monitor-page {
  min-height: 100vh;
  background-color: var(--bg-primary);
  position: relative;
  overflow: hidden;
}

.monitor-main {
  position: relative;
  z-index: 10;
  max-width: 1200px;
  margin: 0 auto;
  padding: 88px 40px 64px;
}

.monitor-bg { position: fixed; inset: 0; pointer-events: none; z-index: 0; }

.monitor-bg__orb {
  position: absolute;
  width: 600px;
  height: 600px;
  top: -200px;
  right: -200px;
  border-radius: 50%;
  filter: blur(100px);
  background: radial-gradient(circle, rgba(14,165,233,0.08) 0%, transparent 70%);
}

.grid-lines {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(148,163,184,0.03) 1px, transparent 1px),
    linear-gradient(90deg, rgba(148,163,184,0.03) 1px, transparent 1px);
  background-size: 60px 60px;
}

.monitor-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 24px;
  margin-bottom: 28px;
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

.page-title { font-size: 2rem; font-weight: 800; color: var(--text-primary); letter-spacing: -0.02em; margin-bottom: 8px; }
.page-subtitle { color: var(--text-secondary); max-width: 680px; }

.header-acoes { display: flex; align-items: center; gap: 10px; margin-top: 52px; }

.live {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  border-radius: 9999px;
  font-size: 0.75rem;
  font-weight: 600;
  white-space: nowrap;
}

.live--on { color: #34d399; background: rgba(16,185,129,0.1); border: 1px solid rgba(16,185,129,0.25); }
.live--pausa { color: var(--text-secondary); background: rgba(148,163,184,0.08); border: 1px solid rgba(148,163,184,0.2); }
.live--off { color: #fbbf24; background: rgba(251,191,36,0.1); border: 1px solid rgba(251,191,36,0.25); }
.live__dot { width: 6px; height: 6px; border-radius: 50%; background: currentColor; }

.btn-secundario {
  padding: 6px 14px;
  border-radius: 8px;
  border: 1px solid var(--border-subtle);
  background: transparent;
  color: var(--text-primary);
  font: inherit;
  font-size: 0.8rem;
  cursor: pointer;
}

.btn-secundario:hover { border-color: var(--border-accent); }

.aviso {
  margin-bottom: 20px;
  padding: 12px 14px;
  border-radius: 10px;
  color: #fbbf24;
  background: rgba(251,191,36,0.08);
  border: 1px solid rgba(251,191,36,0.25);
}

.estado { display: flex; flex-direction: column; align-items: center; gap: 12px; padding: 60px 0; color: var(--text-secondary); }

.spinner {
  width: 32px;
  height: 32px;
  border: 3px solid var(--border-subtle);
  border-top-color: #38bdf8;
  border-radius: 50%;
  animation: girar 0.8s linear infinite;
}

@keyframes girar { to { transform: rotate(360deg); } }

.kpis { display: grid; grid-template-columns: repeat(4, 1fr); gap: 16px; margin-bottom: 16px; }

.kpi, .painel {
  padding: 18px 20px;
  border-radius: var(--radius-lg, 14px);
  background: var(--bg-card, rgba(15,23,42,0.6));
  border: 1px solid var(--border-subtle);
}

.kpi { display: flex; flex-direction: column; gap: 4px; }
.kpi__rotulo { color: var(--text-muted); font-size: 0.78rem; }
.kpi__valor { color: var(--text-primary); font-size: 1.7rem; font-weight: 800; font-variant-numeric: tabular-nums; }
.kpi__extra { color: var(--text-secondary); font-size: 0.78rem; }

.graficos { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; margin-bottom: 16px; }
.detalhes { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }

.painel h2 { color: var(--text-primary); font-size: 0.95rem; font-weight: 700; margin-bottom: 12px; }
.painel__topo { display: flex; justify-content: space-between; align-items: baseline; }
.painel__topo span { color: var(--text-muted); font-size: 0.75rem; }
.painel__nota { color: var(--text-muted); font-size: 0.75rem; margin-top: 8px; }

.grafico { width: 100%; height: 80px; }
.grafico__linha { fill: none; stroke-width: 2; vector-effect: non-scaling-stroke; stroke-linejoin: round; }
.grafico__linha--ordens { stroke: #38bdf8; }
.grafico__linha--latencia { stroke: #a78bfa; }

.lista { display: grid; grid-template-columns: 1fr auto; gap: 8px 16px; margin: 0; font-size: 0.85rem; }
.lista dt { color: var(--text-secondary); }
.lista dd { margin: 0; color: var(--text-primary); text-align: right; font-variant-numeric: tabular-nums; }
.lista small { color: var(--text-muted); }
.lista .alerta { color: #f87171; font-weight: 700; }

.barra { width: 140px; height: 4px; margin-top: 4px; margin-left: auto; border-radius: 2px; background: rgba(148,163,184,0.15); overflow: hidden; }
.barra span { display: block; height: 100%; background: #38bdf8; }

.latencias { width: 100%; border-collapse: collapse; font-size: 0.82rem; font-variant-numeric: tabular-nums; }
.latencias th, .latencias td { padding: 6px 4px; text-align: right; }
.latencias thead th { color: var(--text-muted); font-weight: 500; }
.latencias tbody th { text-align: left; color: var(--text-secondary); font-weight: 500; }
.latencias td { color: var(--text-primary); }

@media (max-width: 900px) {
  .kpis { grid-template-columns: 1fr 1fr; }
  .graficos, .detalhes { grid-template-columns: 1fr; }
  .monitor-main { padding: 88px 20px 48px; }
}
</style>
