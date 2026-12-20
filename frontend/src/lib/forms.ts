import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation } from '@tanstack/react-query'
import { useForm, type DefaultValues, type FieldValues, type Path } from 'react-hook-form'
import { z } from 'zod'
import { constraints } from '@/contracts/constraints'
import { ApiError } from './api'

type Contract = keyof typeof constraints
interface Rule {
  required?: boolean
  minLength?: number
  maxLength?: number
  format?: string
  pattern?: string
}

/** Messages travel as key + params so the same error renders in any language, whoever raised it. */
export const issue = (key: string, params: Record<string, unknown> = {}) => JSON.stringify({ key, params })

export const limit = <C extends Contract>(contract: C, field: keyof (typeof constraints)[C]) =>
  ((constraints[contract] as Record<string, Rule>)[field as string]?.maxLength ?? 0) as number

/** A string rule with exactly the limits, codes and messages of the backend DTO. */
export function text<C extends Contract>(contract: C, field: keyof (typeof constraints)[C]) {
  const r = (constraints[contract] as Record<string, Rule>)[field as string] ?? {}
  return z.string().superRefine((value, ctx) => {
    const fail = (key: string, params?: Record<string, unknown>) => ctx.addIssue({ code: 'custom', message: issue(key, params) })
    if (!value.trim()) {
      if (r.required) fail('validation.required')
      return
    }
    if (r.format === 'email' && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value)) return fail('validation.email')
    if (r.minLength && value.length < r.minLength) return fail('validation.length', { min: r.minLength, max: r.maxLength })
    if (r.maxLength && value.length > r.maxLength)
      return fail(r.minLength ? 'validation.length' : 'validation.maxLength', { min: r.minLength, max: r.maxLength })
  })
}

/** One submit path for every form: client rules first, then backend field errors land on the same fields. */
export function useApiForm<V extends FieldValues, R>(o: {
  schema: z.ZodType<V, V>
  defaults: DefaultValues<NoInfer<V>>
  submit: (values: NoInfer<V>) => Promise<R>
  onSuccess?: (result: R, values: NoInfer<V>) => void
}) {
  // Checked while typing. A new error waits for a short pause, so nobody is corrected in the middle of a word; a fixed one leaves at once.
  // Not on blur: an error appearing as the field loses focus pushes the button away from under the pointer and the click is lost.
  const form = useForm<V>({ resolver: zodResolver(o.schema), defaultValues: o.defaults, mode: 'onChange', delayError: 500 })
  const mutation = useMutation({
    mutationFn: o.submit,
    meta: { inline: true },
    onSuccess: (r, v) => o.onSuccess?.(r, v),
    onError: (e) => {
      if (!(e instanceof ApiError)) return
      const known = e.fieldErrors.filter((f) => f.field in form.getValues())
      known.forEach((f, i) => form.setError(f.field as Path<V>, { message: issue(f.messageKey, f.params) }, { shouldFocus: i === 0 }))
      if (known.length === 0) form.setError('root', { message: issue(e.messageKey, e.params) })
    },
  })
  return {
    form,
    pending: mutation.isPending,
    error: mutation.error,
    onSubmit: form.handleSubmit((v) => mutation.mutateAsync(v).catch(() => undefined)),
  }
}
