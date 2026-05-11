import { createContext, useCallback, useContext, useState, type ReactNode } from 'react'
import * as ToastPrimitive from '@radix-ui/react-toast'

type ShowToast = (message: string, options?: { duration?: number }) => void

const ToastContext = createContext<ShowToast>(() => {})

export function useToast(): ShowToast {
  return useContext(ToastContext)
}

interface ToastItem {
  id: string
  message: string
  duration: number
}

export function Toaster({ children }: { children?: ReactNode }) {
  const [toasts, setToasts] = useState<ToastItem[]>([])

  const showToast: ShowToast = useCallback((message, options) => {
    setToasts(prev => [...prev, { id: crypto.randomUUID(), message, duration: options?.duration ?? 2500 }])
  }, [])

  function dismiss(id: string) {
    setToasts(prev => prev.filter(t => t.id !== id))
  }

  return (
    <ToastContext.Provider value={showToast}>
      <ToastPrimitive.Provider>
        {children}
        {toasts.map(toast => (
          <ToastPrimitive.Root
            key={toast.id}
            duration={toast.duration}
            onOpenChange={(open) => { if (!open) dismiss(toast.id) }}
            className="bg-card border border-border rounded-xl px-4 py-3 shadow-lg flex items-center gap-2 data-[state=open]:animate-in data-[state=closed]:animate-out data-[state=closed]:fade-out-80 data-[state=open]:slide-in-from-bottom-4"
          >
            <ToastPrimitive.Description
              role="status"
              aria-live="polite"
              className="text-sm font-medium text-foreground"
            >
              {toast.message}
            </ToastPrimitive.Description>
          </ToastPrimitive.Root>
        ))}
        <ToastPrimitive.Viewport className="fixed bottom-6 left-1/2 -translate-x-1/2 z-50 flex flex-col gap-2 w-[90vw] max-w-xs focus:outline-none" />
      </ToastPrimitive.Provider>
    </ToastContext.Provider>
  )
}
