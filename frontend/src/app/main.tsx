import '@/design/index.css'
import { createRoot } from 'react-dom/client'
import { prepareDevice } from '@/lib/device'
import { startI18n } from '@/lib/i18n'
import { App } from './App'

prepareDevice()
await startI18n()
createRoot(document.getElementById('root')!).render(<App />)
