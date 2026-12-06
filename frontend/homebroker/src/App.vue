<script setup>
import TopBar from '@/components/TopBar.vue'
import NotificacoesOrdens from '@/components/NotificacoesOrdens.vue'
import StatusConexao from '@/components/StatusConexao.vue'
import { useAuthStore } from '@/stores/authStore'

const authStore = useAuthStore()
</script>

<template>
  <TopBar />
  <StatusConexao v-if="authStore.isAuthenticated" />
  <RouterView />
  <NotificacoesOrdens />
</template>

<style scoped></style>
