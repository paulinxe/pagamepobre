import { type ReactNode } from 'react'
import es from '../locales/es.json'

const t = es.shell

interface AppShellProps {
  children: ReactNode
  bottomSlot?: ReactNode | null
}

export function AppShell({ children, bottomSlot }: AppShellProps) {
  return (
    <div className="min-h-screen-safe bg-background flex flex-col items-center">
      <header className="w-full max-w-md px-4 pt-safe sticky top-0 bg-white backdrop-blur-sm z-10 border-b border-border">
        <div className="h-16 flex items-center gap-3">
          <img
            src="/icons/pwa-512x512.png"
            alt="Logo"
            className="h-10 w-10 rounded-lg"
          />
          <div className="flex flex-col">
            <h1 className="text-lg font-bold text-foreground">{t.title}</h1>
            <p className="text-xs text-muted-foreground">{t.subtitle}</p>
          </div>
        </div>
      </header>
      <main className={`flex-1 w-full max-w-md px-4 flex flex-col ${bottomSlot ? 'pb-24' : 'pb-safe'}`}>
        {children}
      </main>
      {bottomSlot && (
        <div className="fixed bottom-0 inset-x-0 flex justify-center bg-white border-t border-border">
          {bottomSlot}
        </div>
      )}
    </div>
  )
}
