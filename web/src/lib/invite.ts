export function parseInviteToken(url: string, origin: string): string | null {
  try {
    const parsed = new URL(url)
    if (parsed.origin !== origin) return null
    const match = parsed.pathname.match(/^\/join\/([A-Za-z0-9\-_]{8,})$/)
    return match ? match[1] : null
  } catch {
    return null
  }
}

export function openInviteUrl(
  url: string,
  navigate: (path: string) => void,
): boolean {
  const token = parseInviteToken(url, window.location.origin)
  if (!token) return false
  navigate(`/join/${token}`)
  return true
}
