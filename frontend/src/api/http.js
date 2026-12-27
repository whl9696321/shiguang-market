import axios from 'axios'

const http = axios.create({ baseURL: '/api', timeout: 10000 })

http.interceptors.request.use((config) => {
  const token = localStorage.getItem('sg_token')
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

function extractMessage(err) {
  const data = err?.response?.data
  if (typeof data === 'string') return data || err?.message
  if (data) {
    if (typeof data.message === 'string') return data.message
    if (typeof data.error === 'string') return data.error
  }
  return err?.message || '网络异常，请稍后再试'
}

http.interceptors.response.use(
  (r) => r.data,
  (err) => {
    if (err?.response?.status === 401) {
      localStorage.removeItem('sg_token')
      localStorage.removeItem('sg_user')
    }
    return Promise.reject(new Error(extractMessage(err)))
  }
)

export default http
