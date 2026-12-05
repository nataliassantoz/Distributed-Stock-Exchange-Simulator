import api from './api'

const monitoramentoService = {
  async resumo() {
    const response = await api.get('/monitoramento')
    return response.data?.dados ?? null
  },
}

export default monitoramentoService
