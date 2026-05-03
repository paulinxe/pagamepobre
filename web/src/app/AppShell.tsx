import { type ReactNode } from 'react'
import es from '../locales/es.json'

const t = es.shell

interface AppShellProps {
  children: ReactNode
}

// Authenticated app shell: centered max-w-md column for phone-shaped layout on wider viewports (AC #3).
// Header provides app title landmark; main provides content landmark (AC #8).
// Safe-area insets and dvh height ensure correct rendering on notched devices (AC #4, UX-DR16).
export function AppShell({ children }: AppShellProps) {
  return (
    <div className="min-h-screen-safe bg-background flex flex-col items-center">
      <header className="w-full max-w-md px-4 pt-safe sticky top-0 bg-background/95 backdrop-blur-sm z-10">
        <div className="py-4 border-b border-border">
          <h1 className="text-lg font-bold text-foreground">{t.title}</h1>
          <p className="text-xs text-muted-foreground">{t.subtitle}</p>
        </div>
      </header>
      <main className="flex-1 w-full max-w-md px-4 pb-safe">
        {children}
      </main>
    </div>
  )
}
