// What the accessory detector (main process) is asked for, and answers with.

/** The prompts: "a photo of …" scores much higher than the bare noun. Earbuds and headphones count as one kind. */
export const ACCESSORY_LABELS = {
  phone: 'a photo of a smartphone',
  headphones: 'a photo of headphones',
  earbuds: 'a photo of wireless earbuds',
} as const

/** The best score (0…1) of a smartphone, and of headphones or earbuds, over the images of one scan. */
export type AccessoryScores = { phone: number; headphones: number }
