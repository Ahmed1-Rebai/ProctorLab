// What the accessory detector (main process) is asked for, and answers with.

/** The prompts: "a photo of …" scores much higher than the bare noun. Earbuds and headphones count as one kind. */
export const ACCESSORY_LABELS = {
  phone: 'a photo of a smartphone',
  phoneBack: 'a photo of the back of a smartphone',
  headphones: 'a photo of headphones',
  earbuds: 'a photo of wireless earbuds',
  remote: 'a photo of a remote control',
  tv: 'a photo of a television',
} as const

/**
 * The best score (0…1) over the images of one scan: a smartphone (from the front or the back), headphones or earbuds, a
 * remote control, a television.
 */
export type AccessoryScores = { phone: number; headphones: number; remote: number; tv: number }
