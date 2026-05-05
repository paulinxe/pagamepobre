import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import './index.css'
import { AuthProvider } from './app/providers'
import { AppRoutes } from './app/routes'
import { Toaster } from './components/ui/Toast'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <Toaster>
      <AuthProvider>
        <BrowserRouter>
          <AppRoutes />
        </BrowserRouter>
      </AuthProvider>
    </Toaster>
  </StrictMode>,
)
