import { useMutation, useQueryClient, type QueryKey } from '@tanstack/react-query'
import { toast } from '@/design/toast'

/** A button-triggered change: runs, refreshes what it touched, confirms. Failures reach the toaster through the query client. */
export function useAct<V = void, R = unknown>(
  fn: (v: V) => Promise<R>,
  o: { done?: string; refresh?: QueryKey[]; onSuccess?: (r: R, v: V) => void } = {},
) {
  const client = useQueryClient()
  return useMutation({
    mutationFn: fn,
    onSuccess: async (r, v) => {
      await Promise.all((o.refresh ?? []).map((queryKey) => client.invalidateQueries({ queryKey })))
      if (o.done) toast.done(o.done)
      o.onSuccess?.(r, v)
    },
  })
}
