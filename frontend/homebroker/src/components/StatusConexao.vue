<script setup>
import { computed, onUnmounted, ref, watch } from 'vue'
import mercadoTempoReal from '@/services/mercadoTempoReal'

const agora = ref(Date.now())
let relogio = null

const visivel = computed(() => {
  const estado = mercadoTempoReal.estado.value
  return estado === 'reconectando' || estado === 'offline'
    || (estado === 'conectando' && mercadoTempoReal.desconectadoEm.value !== null)
})

const segundosRestantes = computed(() => {
  const proxima = mercadoTempoReal.proximaTentativaEm.value
  if (!proxima) return null
  return Math.max(0, Math.ceil((proxima - agora.value) / 1000))
})

const tempoFora = computed(() => {
  const desde = mercadoTempoReal.desconectadoEm.value
  if (!desde) return null
  const segundos = Math.max(0, Math.floor((agora.value - desde.getTime()) / 1000))
  return segundos < 60 ? `${segundos} s` : `${Math.floor(segundos / 60)} min ${segundos % 60} s`
})

const titulo = computed(() =>
  mercadoTempoReal.estado.value === 'offline' ? 'Você está sem internet' : 'Conexão com o servidor perdida',
)

const detalhe = computed(() => {
  if (mercadoTempoReal.estado.value === 'offline') {
    return 'Reconectaremos assim que a rede voltar.'
  }
  if (segundosRestantes.value !== null) {
    return `Nova tentativa em ${segundosRestantes.value} s (tentativa ${mercadoTempoReal.tentativa.value}).`
  }
  return 'Tentando reconectar...'
})

watch(visivel, (mostrar) => {
  clearInterval(relogio)
  relogio = mostrar ? setInterval(() => { agora.value = Date.now() }, 500) : null
}, { immediate: true })

onUnmounted(() => clearInterval(relogio))
</script>

<template>
  <transition name="status">
    <div v-if="visivel" class="status-conexao" role="alert">
      <span class="status-conexao__icone" aria-hidden="true">
        <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
          <path stroke-linecap="round" stroke-linejoin="round" d="M3 3l18 18M8.5 16.5a5 5 0 017 0M5 12.9a10 10 0 015.3-2.8M19 12.9a10 10 0 00-2.2-1.6M2 8.8a15 15 0 014.2-2.6M22 8.8A15 15 0 0011 5" />
          <circle cx="12" cy="20" r="1" fill="currentColor" />
        </svg>
      </span>
      <div class="status-conexao__texto">
        <strong>{{ titulo }}<span v-if="tempoFora"> há {{ tempoFora }}</span></strong>
        <span>Suas ordens já registradas continuam valendo no servidor. {{ detalhe }}</span>
      </div>
      <button
        v-if="mercadoTempoReal.estado.value !== 'offline'"
        type="button"
        class="status-conexao__botao"
        @click="mercadoTempoReal.reconectarAgora()"
      >
        Reconectar agora
      </button>
    </div>
  </transition>
</template>

<style scoped>
.status-conexao {
  position: fixed;
  top: 76px;
  left: 16px;
  right: 16px;
  margin: 0 auto;
  z-index: 60;
  display: flex;
  align-items: center;
  gap: 12px;
  max-width: 720px;
  padding: 12px 16px;
  border-radius: 14px;
  background: rgba(30, 20, 8, 0.92);
  border: 1px solid rgba(251, 191, 36, 0.35);
  box-shadow: 0 12px 32px rgba(0, 0, 0, 0.35);
  backdrop-filter: blur(12px);
  color: #fde68a;
}

.status-conexao__icone {
  display: flex;
  color: #fbbf24;
  animation: piscar 1.4s ease-in-out infinite;
}

.status-conexao__texto {
  display: flex;
  flex-direction: column;
  gap: 2px;
  flex: 1;
  font-size: 0.8rem;
  color: #fcd34d;
}

.status-conexao__texto strong {
  font-size: 0.9rem;
  color: #fef3c7;
}

.status-conexao__botao {
  padding: 7px 12px;
  border-radius: 9px;
  border: 1px solid rgba(251, 191, 36, 0.45);
  background: rgba(251, 191, 36, 0.12);
  color: #fde68a;
  font-size: 0.8rem;
  font-weight: 600;
  white-space: nowrap;
  cursor: pointer;
}

.status-conexao__botao:hover { background: rgba(251, 191, 36, 0.22); }

@keyframes piscar { 50% { opacity: 0.4; } }

.status-enter-active, .status-leave-active { transition: opacity 0.25s ease, transform 0.25s ease; }
.status-enter-from, .status-leave-to { opacity: 0; transform: translateY(-8px); }

@media (max-width: 640px) {
  .status-conexao { flex-wrap: wrap; top: 68px; }
}
</style>
