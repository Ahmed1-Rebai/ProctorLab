/** Follows the operating system's light or dark setting (the theme's dark tokens use the .dark class). */
export function followSystemColorScheme() {
  const dark = window.matchMedia('(prefers-color-scheme: dark)')
  const apply = () => document.documentElement.classList.toggle('dark', dark.matches)
  apply()
  dark.addEventListener('change', apply)
}
