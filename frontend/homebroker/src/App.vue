<script setup>
import TopBar from '@/components/TopBar.vue'
import NotificacoesOrdens from '@/components/NotificacoesOrdens.vue'
</script>

<template>
  <TopBar />
  <RouterView />
  <NotificacoesOrdens />
</template>

<style scoped></style>
