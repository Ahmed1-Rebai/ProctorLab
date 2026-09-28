export type Me = {
  id: string
  username: string
  name: string | null
  email: string | null
  roles: string[]
}

export async function fetchMe(accessToken: string): Promise<Me> {
  const response = await fetch('/api/me', { headers: { Authorization: `Bearer ${accessToken}` } })
  if (!response.ok) {
    throw new Error(`The API answered ${response.status} to GET /api/me.`)
  }
  return response.json()
}
