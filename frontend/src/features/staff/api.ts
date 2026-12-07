import { api } from '@/lib/api/client'
import type { CreateStaffProfile, StaffProfile } from '@/features/auth/types'

export const staffApi = {
  create: (body: CreateStaffProfile) => api<StaffProfile>('/staff', { authenticated: true, method: 'POST', body: JSON.stringify(body) }),
}
