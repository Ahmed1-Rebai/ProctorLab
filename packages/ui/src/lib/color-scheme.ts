/**
 * Light or dark. The person chooses light, dark, or "system" (follow the operating system); the choice is kept in this
 * browser. The theme's dark tokens apply under the .dark class on <html>.
 */
import { useSyncExternalStore } from 'react'

export type ThemePreference = 'light' | 'dark' | 'system'

const KEY = 'proctorlab-theme'
const media = () => window.matchMedia('(prefers-color-scheme: dark)')
const listeners = new Set<() => void>()

export function themePreference(): ThemePreference {
  try {
    const saved = localStorage.getItem(KEY)
    return saved === 'light' || saved === 'dark' ? saved : 'system'
  } catch {
    return 'system'
  }
}

function apply() {
  const preference = themePreference()
  const dark = preference === 'dark' || (preference === 'system' && media().matches)
  document.documentElement.classList.toggle('dark', dark)
  listeners.forEach((listener) => listener())
}

export function setThemePreference(preference: ThemePreference) {
  try {
    if (preference === 'system') localStorage.removeItem(KEY)
    else localStorage.setItem(KEY, preference)
  } catch {
    // storage unavailable (private window): the choice lasts for this page
  }
  apply()
}

/** Applies the saved choice now and follows the system while the choice is "system". Call once at start-up. */
export function followSystemColorScheme() {
  apply()
  media().addEventListener('change', apply)
  window.addEventListener('storage', (event) => { if (event.key === KEY) apply() })
}

/** The preference, and whether the page is dark now; re-renders when either changes. */
export function useTheme() {
  const preference = useSyncExternalStore(
    (listener) => { listeners.add(listener); return () => { listeners.delete(listener) } },
    themePreference,
  )
  const dark = useSyncExternalStore(
    (listener) => { listeners.add(listener); return () => { listeners.delete(listener) } },
    () => document.documentElement.classList.contains('dark'),
  )
  return { preference, dark, setPreference: setThemePreference }
}
