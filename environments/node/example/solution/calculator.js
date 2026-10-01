// The reference solution of the example exam.
export const add = (a, b) => a + b
export const subtract = (a, b) => a - b
export const multiply = (a, b) => a * b
export const divide = (a, b) => {
  if (b === 0) throw new RangeError('Division by zero')
  return Math.trunc(a / b)
}
export const max = (a, b) => (a >= b ? a : b)
export const min = (a, b) => (a <= b ? a : b)
export const abs = (a) => (a < 0 ? -a : a)
export const power = (base, exponent) => {
  let result = 1
  for (let i = 0; i < exponent; i++) result *= base
  return result
}
export const isEven = (a) => a % 2 === 0
