<script setup>
import { ref, watch, onMounted, onUnmounted } from 'vue'
import ordemService from '@/services/ordemService'

const props = defineProps({
  ordem: { type: Object, required: true },
})
const emit = defineEmits(['fechar'])

const rastro = ref(null)
const carregando = ref(true)
const erro = ref('')
const copiado = ref(false)

const titulos = {
  ORDER_RECEIVED: 'Recebida',
  ORDER_DUPLICATE: 'Reenvio identificado',
  ORDER_REJECTED: 'Recusada',
  RESERVE_CREATED: 'Reserva criada',
  ORDER_REGISTERED: 'Registrada',
  MATCH_FOUND: 'Contraparte encontrada',
  TRADE_EXECUTED: 'Negócio executado',
  ORDER_BOOKED: 'No livro de ofertas',
  ORDER_PARTIALLY_FILLED: 'Execução parcial',
  ORDER_FILLED: 'Executada',
  CANCEL_REQUESTED: 'Cancelamento solicitado',
  RESERVE_RELEASED: 'Reserva liberada',
  ORDER_CANCELLED: 'Cancelada',
  CLIENTS_NOTIFIED: 'Notificação em tempo real',
}

const tons = {
  ORDER_REJECTED: 'erro',
  ORDER_CANCELLED: 'neutro',
  TRADE_EXECUTED: 'sucesso',
  ORDER_FILLED: 'sucesso',
  ORDER_PARTIALLY_FILLED: 'parcial',
  CLIENTS_NOTIFIED: 'info',
}

const rotulos = {
  valorReservado: 'Valor reservado',
  acoesReservadas: 'Ações reservadas',
  valorLiberado: 'Valor liberado',
  acoesLiberadas: 'Ações liberadas',
  sequenciaChegada: 'Sequência de chegada',
  contrapartes: 'Contrapartes',
  ordensContraparte: 'Ordens da contraparte',
  quantidade: 'Quantidade',
  quantidadeRestante: 'Restante',
  quantidadeCancelada: 'Cancelada',
  executada: 'Executada',
  precoExecucao: 'Preço de execução',
  preco: 'Preço',
  ordemContraparte: 'Ordem da contraparte',
  negociacaoId: 'Negócio',
  conexoes: 'Conexões abertas',
  entregues: 'Mensagens entregues',
  quantidadeExecutadaAgora: 'Executada agora',
  motivo: 'Motivo',
  observacao: 'Observação',
}

const ocultos = new Set(['rastreioContraparte', 'chaveEnvio', 'rastreioDoReenvio', 'entregue', 'status', 'tipo', 'operacao', 'ativoId'])
const monetarios = new Set(['valorReservado', 'valorLiberado', 'precoExecucao', 'preco'])

function detalhesVisiveis(etapa) {
  return Object.entries(etapa.detalhes)
    .filter(([chave]) => !ocultos.has(chave))
    .map(([chave, valor]) => ({ chave, rotulo: rotulos[chave] ?? chave, valor: formatarValor(chave, valor) }))
}

function formatarValor(chave, valor) {
  if (Array.isArray(valor)) return valor.map((v) => `#${v}`).join(', ')
  if (monetarios.has(chave)) return Number(valor).toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' })
  if (chave === 'ordemContraparte' || chave === 'negociacaoId') return `#${valor}`
  return String(valor)
}

function formatarHora(iso) {
  if (!iso) return 'Horário não registrado'
  const data = new Date(iso)
  return `${data.toLocaleTimeString('pt-BR')}.${String(data.getMilliseconds()).padStart(3, '0')}`
}

function intervalo(indice) {
  const etapas = rastro.value?.etapas ?? []
  if (indice === 0 || !etapas[indice].momento || !etapas[indice - 1].momento) return ''
  const ms = new Date(etapas[indice].momento) - new Date(etapas[indice - 1].momento)
  if (ms < 1) return '+<1 ms'
  return ms < 1000 ? `+${ms} ms` : `+${(ms / 1000).toFixed(1)} s`
}

function notificacaoPendente(etapa) {
  return etapa.etapa === 'CLIENTS_NOTIFIED' && etapa.detalhes.entregue === false
}

async function carregar() {
  erro.value = ''
  try {
    rastro.value = await ordemService.rastrear(props.ordem.id)
  } catch (e) {
    erro.value = e?.response?.status === 404
      ? 'Ordem não encontrada.'
      : 'Não foi possível carregar o rastreamento desta ordem.'
  } finally {
    carregando.value = false
  }
}

async function copiar() {
  if (!rastro.value?.rastreio) return
  try {
    await navigator.clipboard.writeText(rastro.value.rastreio)
    copiado.value = true
    setTimeout(() => { copiado.value = false }, 1500)
  } catch {
    copiado.value = false
  }
}

function aoTeclar(evento) {
  if (evento.key === 'Escape') emit('fechar')
}

watch(() => [props.ordem.status, props.ordem.quantidadeRestante], carregar)

onMounted(() => {
  carregar()
  window.addEventListener('keydown', aoTeclar)
})

onUnmounted(() => window.removeEventListener('keydown', aoTeclar))
</script>

<template>
  <div class="rastro-fundo" @click.self="emit('fechar')">
    <aside class="rastro" role="dialog" aria-modal="true" aria-labelledby="rastro-titulo">
      <header class="rastro__cabecalho">
        <div>
          <p class="rastro__sobre">Ordem #{{ ordem.id }} · {{ ordem.tipo === 'COMPRA' ? 'Compra' : 'Venda' }} de {{ ordem.ticker }}</p>
          <h2 id="rastro-titulo" class="rastro__titulo">Rastreamento da ordem</h2>
        </div>
        <button class="rastro__fechar" aria-label="Fechar" @click="emit('fechar')">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
            <path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12" />
          </svg>
        </button>
      </header>

      <div v-if="carregando" class="rastro__estado">Carregando...</div>
      <div v-else-if="erro" class="rastro__estado rastro__estado--erro">{{ erro }}</div>

      <template v-else>
        <div class="rastro__codigo">
          <span class="rastro__codigo-rotulo">Código de rastreio</span>
          <button class="rastro__codigo-valor" title="Copiar" @click="copiar">
            {{ rastro.rastreio || '—' }}
            <span class="rastro__copiado">{{ copiado ? 'Copiado' : 'Copiar' }}</span>
          </button>
          <p class="rastro__dica">
            Use este código para encontrar a ordem nos logs do servidor.
          </p>
        </div>

        <p v-if="rastro.origem === 'banco'" class="rastro__aviso">
          Os eventos detalhados desta ordem não estão mais na memória do servidor. A linha do tempo abaixo foi reconstruída a partir do banco de dados.
        </p>
        <p v-else-if="rastro.origem === 'misto'" class="rastro__aviso">
          O início desta ordem foi reconstruído a partir do banco de dados; os eventos seguintes vêm do registro detalhado do servidor.
        </p>

        <ol class="linha">
          <li
            v-for="(etapa, indice) in rastro.etapas"
            :key="indice"
            class="linha__item"
            :class="[`linha__item--${tons[etapa.etapa] ?? 'padrao'}`, { 'linha__item--pendente': notificacaoPendente(etapa) }]"
          >
            <span class="linha__ponto"></span>
            <div class="linha__conteudo">
              <div class="linha__topo">
                <strong>{{ titulos[etapa.etapa] ?? etapa.etapa }}</strong>
                <span class="linha__hora">{{ formatarHora(etapa.momento) }} <em>{{ intervalo(indice) }}</em></span>
              </div>
              <p class="linha__descricao">{{ etapa.descricao }}</p>
              <dl v-if="detalhesVisiveis(etapa).length" class="linha__detalhes">
                <template v-for="detalhe in detalhesVisiveis(etapa)" :key="detalhe.chave">
                  <dt>{{ detalhe.rotulo }}</dt>
                  <dd>{{ detalhe.valor }}</dd>
                </template>
              </dl>
              <code class="linha__evento">{{ etapa.etapa }}</code>
            </div>
          </li>
        </ol>
      </template>
    </aside>
  </div>
</template>

<style scoped>
.rastro-fundo {
  position: fixed;
  inset: 0;
  z-index: 2000;
  display: flex;
  justify-content: flex-end;
  background: rgba(2, 6, 23, 0.6);
  backdrop-filter: blur(2px);
}

.rastro {
  width: min(480px, 100%);
  height: 100%;
  overflow-y: auto;
  padding: 24px;
  background: var(--bg-secondary, #0f172a);
  border-left: 1px solid var(--border-subtle);
  box-shadow: -12px 0 40px rgba(0, 0, 0, 0.35);
}

.rastro__cabecalho {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
  margin-bottom: 20px;
}

.rastro__sobre { color: var(--text-muted); font-size: 0.8rem; margin-bottom: 4px; }
.rastro__titulo { color: var(--text-primary); font-size: 1.25rem; font-weight: 700; }

.rastro__fechar {
  padding: 6px;
  border-radius: 8px;
  border: 1px solid var(--border-subtle);
  background: transparent;
  color: var(--text-secondary);
  cursor: pointer;
}

.rastro__fechar:hover { color: var(--text-primary); }

.rastro__estado { padding: 40px 0; text-align: center; color: var(--text-secondary); }
.rastro__estado--erro { color: #f87171; }

.rastro__codigo {
  padding: 14px;
  margin-bottom: 16px;
  border-radius: 10px;
  border: 1px solid rgba(14, 165, 233, 0.25);
  background: rgba(14, 165, 233, 0.06);
}

.rastro__codigo-rotulo { display: block; color: var(--text-muted); font-size: 0.72rem; text-transform: uppercase; letter-spacing: 0.06em; }

.rastro__codigo-valor {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  margin: 6px 0;
  padding: 0;
  border: 0;
  background: transparent;
  color: #38bdf8;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 0.95rem;
  font-weight: 600;
  cursor: pointer;
  text-align: left;
}

.rastro__copiado { color: var(--text-muted); font-family: inherit; font-size: 0.72rem; font-weight: 500; }
.rastro__dica { color: var(--text-muted); font-size: 0.75rem; }

.rastro__aviso {
  margin-bottom: 16px;
  padding: 10px 12px;
  border-radius: 8px;
  background: rgba(245, 158, 11, 0.08);
  border: 1px solid rgba(245, 158, 11, 0.25);
  color: #fbbf24;
  font-size: 0.8rem;
}

.linha { list-style: none; margin: 0; padding: 0; }

.linha__item {
  --cor: #94a3b8;
  position: relative;
  padding: 0 0 18px 26px;
}

.linha__item::before {
  content: '';
  position: absolute;
  left: 5px;
  top: 14px;
  bottom: 0;
  width: 2px;
  background: var(--border-subtle);
}

.linha__item:last-child::before { display: none; }
.linha__item--sucesso { --cor: #34d399; }
.linha__item--parcial { --cor: #22d3ee; }
.linha__item--erro { --cor: #f87171; }
.linha__item--info { --cor: #38bdf8; }
.linha__item--neutro { --cor: #64748b; }
.linha__item--pendente { --cor: #fbbf24; }

.linha__ponto {
  position: absolute;
  left: 0;
  top: 4px;
  width: 12px;
  height: 12px;
  border-radius: 50%;
  background: var(--cor);
  box-shadow: 0 0 0 4px color-mix(in srgb, var(--cor) 18%, transparent);
}

.linha__topo { display: flex; justify-content: space-between; gap: 12px; color: var(--text-primary); font-size: 0.9rem; }
.linha__hora { color: var(--text-muted); font-size: 0.75rem; font-variant-numeric: tabular-nums; white-space: nowrap; }
.linha__hora em { color: var(--cor); font-style: normal; margin-left: 4px; }
.linha__descricao { color: var(--text-secondary); font-size: 0.8rem; margin: 2px 0 6px; }

.linha__detalhes {
  display: grid;
  grid-template-columns: auto 1fr;
  gap: 2px 12px;
  margin: 0 0 6px;
  font-size: 0.78rem;
}

.linha__detalhes dt { color: var(--text-muted); }
.linha__detalhes dd { margin: 0; color: var(--text-primary); font-variant-numeric: tabular-nums; }

.linha__evento {
  color: var(--cor);
  font-size: 0.68rem;
  opacity: 0.8;
}
</style>
