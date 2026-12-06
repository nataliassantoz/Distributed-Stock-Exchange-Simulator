import api from './api'

const salaService = {
  async consultar() {
    const response = await api.get('/sala')
    const dados = response.data?.dados ?? {}
    const participantes = Array.isArray(dados.participantes) ? dados.participantes : []
    return {
      presente: Boolean(dados.presente),
      quantidade: Number(dados.quantidade ?? participantes.length),
      participantes: participantes.map((p) => ({
        investidorId: p.investidorId,
        nome: p.nome,
        entrouEm: p.entrouEm,
      })),
    }
  },
}

export default salaService
