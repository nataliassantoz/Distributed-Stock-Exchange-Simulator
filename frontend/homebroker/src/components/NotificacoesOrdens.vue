<script setup>
import { watch, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/authStore'
import { useNotificacoesStore } from '@/stores/notificacoesStore'

const router = useRouter()
const authStore = useAuthStore()
const store = useNotificacoesStore()

watch(
  () => authStore.isAuthenticated,
  (autenticado) => (autenticado ? store.iniciar() : store.parar()),
  { immediate: true },
)

watch(
  () => store.sessaoExpirada,
  (expirada) => {
    if (!expirada) return
    store.sessaoExpirada = false
    authStore.logout()
    router.push({ path: '/login', query: { sessao: 'expirada' } })
  },
)

onUnmounted(() => store.parar())

function abrir(notificacao) {
  store.remover(notificacao.id)
  const destinos = { evento: '/simulacao', recuperacao: '/carteira', recusada: '/ordens', sala: '/mercado' }
  router.push(destinos[notificacao.tipo] ?? '/minhas-ordens')
}
</script>

<template>
  <div class="notificacoes" aria-live="polite" role="status">
    <TransitionGroup name="notificacao">
      <div
        v-for="notificacao in store.notificacoes"
        :key="notificacao.id"
        class="notificacao"
        :class="`notificacao--${notificacao.tipo}`"
      >
        <span class="notificacao__barra"></span>
        <button type="button" class="notificacao__corpo" @click="abrir(notificacao)">
          <strong class="notificacao__titulo">{{ notificacao.titulo }}</strong>
          <span class="notificacao__texto">{{ notificacao.texto }}</span>
        </button>
        <button
          type="button"
          class="notificacao__fechar"
          aria-label="Fechar notificação"
          @click="store.remover(notificacao.id)"
        >
          ×
        </button>
      </div>
    </TransitionGroup>
  </div>
</template>

<style scoped>
.notificacoes {
  position: fixed;
  right: 20px;
  bottom: 20px;
  z-index: 1000;
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: min(360px, calc(100vw - 40px));
  pointer-events: none;
}

.notificacao {
  position: relative;
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 12px 12px 12px 16px;
  border-radius: 12px;
  background: rgba(15, 23, 42, 0.92);
  backdrop-filter: blur(16px);
  -webkit-backdrop-filter: blur(16px);
  border: 1px solid rgba(148, 163, 184, 0.15);
  box-shadow: 0 12px 32px rgba(0, 0, 0, 0.35);
  overflow: hidden;
  pointer-events: auto;
}

.notificacao__barra {
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  width: 4px;
  background: #94a3b8;
}

.notificacao--compra .notificacao__barra { background: #34d399; }
.notificacao--venda .notificacao__barra { background: #f87171; }
.notificacao--cancelada .notificacao__barra { background: #fbbf24; }
.notificacao--evento .notificacao__barra { background: #a78bfa; }
.notificacao--recuperacao .notificacao__barra { background: #22d3ee; }
.notificacao--recusada .notificacao__barra { background: #ef4444; }
.notificacao--sala .notificacao__barra { background: #60a5fa; }

.notificacao__corpo {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 2px;
  text-align: left;
  background: none;
  border: none;
  padding: 0;
  cursor: pointer;
  color: inherit;
  font: inherit;
}

.notificacao__titulo {
  font-size: 0.8rem;
  font-weight: 700;
  color: #f1f5f9;
}

.notificacao__texto {
  font-size: 0.78rem;
  color: #cbd5e1;
  line-height: 1.4;
}

.notificacao__fechar {
  background: none;
  border: none;
  color: #94a3b8;
  font-size: 1.1rem;
  line-height: 1;
  cursor: pointer;
  padding: 0 2px;
}

.notificacao__fechar:hover { color: #f1f5f9; }

.notificacao-enter-active,
.notificacao-leave-active {
  transition: all 0.25s ease;
}

.notificacao-enter-from,
.notificacao-leave-to {
  opacity: 0;
  transform: translateX(24px);
}
</style>
