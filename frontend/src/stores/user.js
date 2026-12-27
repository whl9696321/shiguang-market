import { defineStore } from 'pinia'
import http from '../api/http'

function readUser() {
  try {
    const raw = localStorage.getItem('sg_user')
    if (!raw) return null
    const parsed = JSON.parse(raw)
    return parsed == null ? null : parsed
  } catch {
    localStorage.removeItem('sg_user')
    return null
  }
}

export const useUserStore = defineStore('user', {
  state: () => ({
    token: localStorage.getItem('sg_token') || '',
    user: readUser(),
    stats: null
  }),
  getters: {
    isLogin: (s) => !!s.token
  },
  actions: {
    setSession({ token, user } = {}) {
      if (token == null || token === '') {
        this.logout()
        return
      }
      this.token = token
      this.user = user ?? null
      localStorage.setItem('sg_token', token)
      localStorage.setItem('sg_user', JSON.stringify(this.user))
    },
    async login(payload) {
      const data = await http.post('/auth/login', payload)
      this.setSession(data)
      return data
    },
    async register(payload) {
      const data = await http.post('/auth/register', payload)
      this.setSession(data)
      return data
    },
    async fetchMe() {
      if (!this.token) return
      try {
        const data = await http.get('/auth/me')
        this.user = data.user
        this.stats = data.stats
      } catch {
        this.logout()
      }
    },
    logout() {
      this.token = ''
      this.user = null
      this.stats = null
      localStorage.removeItem('sg_token')
      localStorage.removeItem('sg_user')
    }
  }
})
