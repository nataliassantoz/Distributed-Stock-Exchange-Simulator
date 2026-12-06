import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import authService from '@/services/authService'

export const useAuthStore = defineStore('auth', () => {
  const SESSAO_ATIVA = 'authenticated'
  if (localStorage.getItem('hb_token') && localStorage.getItem('hb_token') !== SESSAO_ATIVA) {
    localStorage.setItem('hb_token', SESSAO_ATIVA)
  }
  const token = ref(localStorage.getItem('hb_token') ?? null)
  const usuario = ref(
    localStorage.getItem('hb_usuario')
      ? JSON.parse(localStorage.getItem('hb_usuario'))
      : null
  )
  const loading = ref(false)
  const error = ref(null)

  const isAuthenticated = computed(() => !!token.value)
  const nomeUsuario = computed(() => usuario.value?.nome ?? '')

  async function login(credentials) {
    loading.value = true
    error.value = null
    try {
      const data = await authService.login(credentials)
      _persistSession(data)
      return data
    } catch (err) {
      error.value = _extractMessage(err, 'Email ou senha inválidos.')
      throw err
    } finally {
      loading.value = false
    }
  }

  async function register(payload) {
    loading.value = true
    error.value = null
    try {
      await authService.register({
        nome: payload.nome,
        email: payload.email,
        senha: payload.senha,
      })
      return await login({
        email: payload.email,
        senha: payload.senha,
      })
    } catch (err) {
      error.value = _extractMessage(err, 'Erro ao criar conta. Verifique os dados e tente novamente.')
      throw err
    } finally {
      loading.value = false
    }
  }

  function logout() {
    authService.logout()
    _clearSession()
  }

  function _persistSession(data) {
    const session = data?.dados ?? data
    token.value = SESSAO_ATIVA
    usuario.value = session?.usuario || session
    localStorage.setItem('hb_token', token.value)
    localStorage.setItem('hb_usuario', JSON.stringify(usuario.value))
  }

  function _clearSession() {
    token.value = null
    usuario.value = null
    localStorage.removeItem('hb_token')
    localStorage.removeItem('hb_usuario')
  }

  function _extractMessage(err, fallback) {
    if (!err.response?.data) return fallback

    const data = err.response.data
    if (data.msgUsuario) return data.msgUsuario
    if (data.msgTecnica) return data.msgTecnica
    if (data.detail) return data.detail

    if (data.erros && typeof data.erros === 'object') {
      const firstKey = Object.keys(data.erros)[0]
      return data.erros[firstKey] || fallback
    }

    return data.message || fallback
  }

  return {
    token,
    usuario,
    loading,
    error,
    isAuthenticated,
    nomeUsuario,
    login,
    register,
    logout,
  }
})
