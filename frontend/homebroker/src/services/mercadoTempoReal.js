import { ref } from 'vue'

const RECONEXAO_MAX_MS = 15000

const conectado = ref(false)
const ouvintes = new Set()

let socket = null
let tentativasReconexao = 0
let timerReconexao = null

function urlTempoReal() {
  const protocolo = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  return `${protocolo}//${window.location.host}/ws/mercado`
}

function notificar(evento) {
  ouvintes.forEach((ouvinte) => ouvinte(evento))
}

function conectar() {
  if (socket && socket.readyState <= WebSocket.OPEN) return

  const conexao = new WebSocket(urlTempoReal())
  socket = conexao

  conexao.onopen = () => {
    conectado.value = true
    tentativasReconexao = 0
    notificar({ tipo: 'RECONECTADO' })
  }

  conexao.onmessage = (mensagem) => {
    try {
      const evento = JSON.parse(mensagem.data)
      if (evento?.tipo) notificar(evento)
    } catch {
      return
    }
  }

  conexao.onclose = () => {
    if (socket !== conexao) return
    conectado.value = false
    socket = null
    if (ouvintes.size === 0) return
    const espera = Math.min(1000 * 2 ** tentativasReconexao, RECONEXAO_MAX_MS)
    tentativasReconexao += 1
    timerReconexao = setTimeout(conectar, espera)
  }
}

function desconectar() {
  clearTimeout(timerReconexao)
  timerReconexao = null
  tentativasReconexao = 0
  const conexao = socket
  socket = null
  conectado.value = false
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
  inscrever,
}
