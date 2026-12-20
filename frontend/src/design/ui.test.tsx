import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Tooltip } from 'radix-ui'
import { useState } from 'react'
import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '@/lib/api'
import { setLanguage } from '@/lib/i18n'
import { Button, ErrorState, Loaded, Meter, Pagination, Select, Switch } from './ui'

describe('controls', () => {
  it('a busy button cannot be pressed twice', async () => {
    const press = vi.fn()
    render(
      <Button loading onClick={press}>
        Send
      </Button>,
    )
    await userEvent.click(screen.getByRole('button'))
    expect(press).not.toHaveBeenCalled()
  })
  it('a select works from the keyboard', async () => {
    const Host = () => {
      const [v, set] = useState<'a' | 'b'>('a')
      return (
        <Select
          value={v}
          onChange={set}
          aria-label="Letter"
          options={[
            { value: 'a', label: 'Alpha' },
            { value: 'b', label: 'Beta' },
          ]}
        />
      )
    }
    render(<Host />)
    screen.getByRole('combobox').focus()
    await userEvent.keyboard('{Enter}{ArrowDown}{Enter}')
    expect(screen.getByRole('combobox')).toHaveTextContent('Beta')
  })
  it('a switch says what it is and whether it is on', async () => {
    const change = vi.fn()
    render(<Switch label="Share" checked={false} onChange={change} />)
    await userEvent.click(screen.getByRole('switch', { name: 'Share' }))
    expect(change).toHaveBeenCalledWith(true)
  })
  it('pages stop at both ends', () => {
    render(
      <Tooltip.Provider>
        <Pagination page={0} size={20} total={30} onChange={() => undefined} />
      </Tooltip.Provider>,
    )
    const [back, next] = screen.getAllByRole('button')
    expect(back).toBeDisabled()
    expect(next).toBeEnabled()
  })
  it('a meter is readable without seeing it', () => {
    render(<Meter value={0.4} label="Used" />)
    expect(screen.getByRole('meter', { name: 'Used' })).toHaveAttribute('aria-valuenow')
  })
})

describe('failures', () => {
  it('show a reference only when support could use it, and offer another try', async () => {
    const retry = vi.fn()
    const { rerender } = render(
      <ErrorState error={new ApiError('SERVICE_UNAVAILABLE', 'error.serviceUnavailable', 503, {}, [], 'feedbeef1234')} retry={retry} />,
    )
    expect(screen.getByRole('alert')).toHaveTextContent('feedbeef')
    await userEvent.click(within(screen.getByRole('alert')).getByRole('button'))
    expect(retry).toHaveBeenCalled()
    rerender(<ErrorState error={new ApiError('NOT_FOUND', 'error.notFound', 404, {}, [], 'feedbeef1234')} />)
    expect(screen.getByRole('alert')).not.toHaveTextContent('feedbeef')
  })
  it('keep data on screen when only a refresh failed', () => {
    render(<Loaded query={{ data: 'kept', error: new Error('x'), isPending: false, refetch: () => undefined }}>{(d) => <p>{d}</p>}</Loaded>)
    expect(screen.getByText('kept')).toBeInTheDocument()
  })
  it('are worded in Arabic for an Arabic reader, even when the key is unknown', async () => {
    await setLanguage('ar')
    render(<ErrorState error={new ApiError('NEW_CODE', 'error.doesNotExist', 500)} />)
    expect(screen.getByRole('heading').textContent).toMatch(/[\u0600-\u06ff]/)
  })
})
