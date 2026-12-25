import { defineStore } from 'pinia'
import http from '../api/http'

export const useUserStore = defineStore('user', {
  state: () => ({
    token: localStorage.getItem('sg_token') || '',
    user: JSON.parse(localStorage.getItem('sg_user') || 'null'),
    stats: null
  }),
  getters: {
    isLogin: (s) => !!s.token
  },
  actions: {
    setSession({ token, user }) {
      this.token = token
      this.user = user
      localStorage.setItem('sg_token', token)
      localStorage.setItem('sg_user', JSON.stringify(user))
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