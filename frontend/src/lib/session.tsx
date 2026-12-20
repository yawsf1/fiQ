import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect } from 'react'
import { get, type Bootstrap } from './api'

export const SESSION = ['session'] as const

export function useBootstrap() {
  return useQuery({ queryKey: SESSION, queryFn: ({ signal }) => get<Bootstrap>('/api/v1/auth/session', signal), staleTime: 60_000 })
}
export const useMe = () => useBootstrap().data?.me ?? null

/** Any 401 drops the cached identity; guarded routes then send the visitor to sign in and back. */
export function useSignedOutListener() {
  const client = useQueryClient()
  useEffect(() => {
    const drop = () => {
      if (client.getQueryData<Bootstrap>(SESSION)?.me) {
        client.removeQueries({ predicate: (q) => q.queryKey[0] !== 'session' && q.queryKey[0] !== 'public' })
        client.setQueryData<Bootstrap>(SESSION, (b) => b && { ...b, me: null })
      }
    }
    window.addEventListener('fiq:signed-out', drop)
    return () => window.removeEventListener('fiq:signed-out', drop)
  }, [client])
}
