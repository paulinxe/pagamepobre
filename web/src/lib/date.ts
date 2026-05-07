export function formatDate(iso: string): string {
  return new Date(iso).toLocaleDateString('es', {
    day: 'numeric',
    month: 'numeric',
    year: 'numeric',
  })
}

export function timeAgo(iso: string): string {
  const date = new Date(iso)
  const now = new Date()
  const diffMs = now.getTime() - date.getTime()
  const diffDays = Math.floor(diffMs / (1000 * 60 * 60 * 24))

  if (diffDays <= 0) return 'Se unió hoy'
  if (diffDays === 1) return 'Se unió ayer'
  return `Se unió hace ${diffDays} días`
}

const AVATAR_PALETTE = [
  { bg: 'hsl(250, 80%, 95%)', text: 'hsl(250, 60%, 45%)' },
  { bg: 'hsl(160, 70%, 92%)', text: 'hsl(160, 60%, 35%)' },
  { bg: 'hsl(25, 90%, 94%)', text: 'hsl(25, 70%, 40%)' },
  { bg: 'hsl(200, 80%, 94%)', text: 'hsl(200, 60%, 40%)' },
  { bg: 'hsl(340, 80%, 95%)', text: 'hsl(340, 60%, 45%)' },
  { bg: 'hsl(140, 60%, 93%)', text: 'hsl(140, 50%, 35%)' },
]

export function avatarStyle(input: string): { bg: string; text: string } {
  let hash = 0
  for (let i = 0; i < input.length; i++) {
    hash = input.charCodeAt(i) + ((hash << 5) - hash)
  }
  const idx = Math.abs(hash) % AVATAR_PALETTE.length
  return AVATAR_PALETTE[idx]
}
