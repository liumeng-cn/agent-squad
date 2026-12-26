import { apiGet, apiPost } from '../../../shared/http/http'
import type { Login } from '../model/auth'

export const loginApi = (phone: string, verificationCode: string) => apiPost<Login>('/gateway/auth/login', { phone, verificationCode })
export const meApi = () => apiGet<Login>('/gateway/auth/me')
export const logoutApi = () => apiPost<void>('/gateway/auth/logout')
