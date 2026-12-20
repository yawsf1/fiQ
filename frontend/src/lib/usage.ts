import { useQuery } from '@tanstack/react-query'
import { get, type CheckUsage } from './api'

export const USAGE = ['usage'] as const
export const useCheckUsage = () =>
  useQuery({ queryKey: USAGE, queryFn: ({ signal }) => get<CheckUsage>('/api/v1/submissions/usage', signal) })
