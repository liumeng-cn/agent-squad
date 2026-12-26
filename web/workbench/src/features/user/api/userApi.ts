import { apiPost } from '../../../shared/http/http'
import type { User } from '../model/user'

export const registerApi = (phone: string, verificationCode: string) => apiPost<User>('/admin/users/register', { phone, verificationCode })
export const updateUserApi = (displayName: string, version: number) => apiPost<User>('/admin/users/me', { displayName, version })
