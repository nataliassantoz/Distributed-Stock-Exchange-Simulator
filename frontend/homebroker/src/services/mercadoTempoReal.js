import { ref } from 'vue'
import api from './api'

const RECONEXAO_MAX_MS = 15000

const conectado = ref(false)
const investidoresConectados = ref(null)
const ouvintes = new Set()

let socket = null
let tentativasReconexao = 0
let timerReconexao = null
let ultimaSequencia = null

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
  const espera = Math.min(1000 * 2 ** tentativasReconexao, RECONEXAO_MAX_MS)
  tentativasReconexao += 1
  timerReconexao = setTimeout(conectar, espera)
}

function conectar() {
  if (socket && socket.readyState <= WebSocket.OPEN) return

  const conexao = new WebSocket(urlTempoReal())
  socket = conexao
  let abriu = false

  conexao.onopen = () => {
    abriu = true
    conectado.value = true
    tentativasReconexao = 0
    ultimaSequencia = null
    notificar({ tipo: 'RECONECTADO' })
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
    agendarReconexao(abriu)
  }
}

function desconectar() {
  clearTimeout(timerReconexao)
  timerReconexao = null
  tentativasReconexao = 0
  ultimaSequencia = null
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
  inscrever,
}
