import { ref } from 'vue'
import api from './api'

const RECONEXAO_MAX_MS = 15000

const conectado = ref(false)
const investidoresConectados = ref(null)
const estado = ref('desligado')
const tentativa = ref(0)
const proximaTentativaEm = ref(null)
const desconectadoEm = ref(null)
const ouvintes = new Set()

let socket = null
let tentativasReconexao = 0
let timerReconexao = null
let ultimaSequencia = null
let jaConectou = false
let monitorandoRede = false

function navegadorOnline() {
  return typeof navigator === 'undefined' || navigator.onLine !== false
}

function aoFicarOffline() {
  if (ouvintes.size === 0) return
  estado.value = 'offline'
  if (!desconectadoEm.value) desconectadoEm.value = new Date()
  clearTimeout(timerReconexao)
  timerReconexao = null
  proximaTentativaEm.value = null
  const conexao = socket
  socket = null
  conectado.value = false
  conexao?.close()
}

function aoVoltarOnline() {
  if (ouvintes.size === 0) return
  reconectarAgora()
}

function monitorarRede() {
  if (monitorandoRede || typeof window === 'undefined') return
  monitorandoRede = true
  window.addEventListener('offline', aoFicarOffline)
  window.addEventListener('online', aoVoltarOnline)
}

function pararMonitoramentoRede() {
  if (!monitorandoRede) return
  monitorandoRede = false
  window.removeEventListener('offline', aoFicarOffline)
  window.removeEventListener('online', aoVoltarOnline)
}

function urlTempoReal() {
  const protocolo = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  return `${protocolo}//${window.location.host}/ws/mercado`
}

function notificar(evento) {
  ouvintes.forEach((ouvinte) => ouvinte(evento))
}

function conferirSequencia(evento) {
  const sequencia = Number(evento.sequencia)
  if (!Number.isFinite(sequencia)) return
  const anterior = ultimaSequencia
  ultimaSequencia = sequencia
  if (anterior !== null && sequencia > anterior + 1) {
    notificar({ tipo: 'RESSINCRONIZAR', perdidos: sequencia - anterior - 1 })
  }
}

function tratarMensagem(evento) {
  if (evento.tipo === 'INVESTIDORES_CONECTADOS') {
    investidoresConectados.value = Number(evento.quantidade)
  } else if (evento.tipo === 'MERCADO_ATUALIZADO') {
    conferirSequencia(evento)
  }
  notificar(evento)
}

async function sessaoExpirou() {
  try {
    await api.get('/auth/me')
    return false
  } catch (err) {
    return err?.response?.status === 401
  }
}

async function agendarReconexao(abriu) {
  if (!abriu && (await sessaoExpirou())) {
    if (ouvintes.size > 0) notificar({ tipo: 'SESSAO_EXPIRADA' })
    return
  }
  if (ouvintes.size === 0 || socket) return
  if (!navegadorOnline()) {
    estado.value = 'offline'
    return
  }
  const espera = Math.min(1000 * 2 ** tentativasReconexao, RECONEXAO_MAX_MS)
  tentativasReconexao += 1
  tentativa.value = tentativasReconexao
  estado.value = 'reconectando'
  proximaTentativaEm.value = Date.now() + espera
  timerReconexao = setTimeout(conectar, espera)
}

function reconectarAgora() {
  if (ouvintes.size === 0 || (socket && socket.readyState <= WebSocket.OPEN)) return
  clearTimeout(timerReconexao)
  timerReconexao = null
  tentativasReconexao = 0
  conectar()
}

function conectar() {
  if (socket && socket.readyState <= WebSocket.OPEN) return
  monitorarRede()
  timerReconexao = null
  proximaTentativaEm.value = null
  if (!jaConectou) estado.value = 'conectando'

  const conexao = new WebSocket(urlTempoReal())
  socket = conexao
  let abriu = false

  conexao.onopen = () => {
    abriu = true
    const aposQueda = jaConectou
    const foraDesde = desconectadoEm.value
    jaConectou = true
    conectado.value = true
    estado.value = 'conectado'
    tentativa.value = 0
    desconectadoEm.value = null
    tentativasReconexao = 0
    ultimaSequencia = null
    notificar({ tipo: 'RECONECTADO', aposQueda, desconectadoEm: foraDesde })
  }

  conexao.onmessage = (mensagem) => {
    let evento
    try {
      evento = JSON.parse(mensagem.data)
    } catch {
      return
    }
    if (evento?.tipo) tratarMensagem(evento)
  }

  conexao.onclose = () => {
    if (socket !== conexao) return
    conectado.value = false
    investidoresConectados.value = null
    socket = null
    if (ouvintes.size === 0) return
    if (jaConectou && !desconectadoEm.value) desconectadoEm.value = new Date()
    if (jaConectou && abriu) notificar({ tipo: 'DESCONECTADO' })
    agendarReconexao(abriu)
  }
}

function desconectar() {
  clearTimeout(timerReconexao)
  timerReconexao = null
  tentativasReconexao = 0
  ultimaSequencia = null
  jaConectou = false
  estado.value = 'desligado'
  tentativa.value = 0
  proximaTentativaEm.value = null
  desconectadoEm.value = null
  pararMonitoramentoRede()
  const conexao = socket
  socket = null
  conectado.value = false
  investidoresConectados.value = null
  conexao?.close()
}

function inscrever(ouvinte) {
  ouvintes.add(ouvinte)
  conectar()

  return () => {
    ouvintes.delete(ouvinte)
    if (ouvintes.size === 0) desconectar()
  }
}

export default {
  conectado,
  investidoresConectados,
  estado,
  tentativa,
  proximaTentativaEm,
  desconectadoEm,
  inscrever,
  reconectarAgora,
}
