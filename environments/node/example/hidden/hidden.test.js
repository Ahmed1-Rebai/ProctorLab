import assert from 'node:assert/strict'
import { test } from 'node:test'
import { abs, add, divide, isEven, max, min, multiply, power, subtract } from './calculator.js'

test('adds', () => {
  assert.equal(add(3, 4), 7)
  assert.equal(add(2, -3), -1)
})

test('subtracts', () => {
  assert.equal(subtract(3, 2), 1)
  assert.equal(subtract(0, 5), -5)
})

test('multiplies', () => {
  assert.equal(multiply(3, 4), 12)
  assert.equal(multiply(0, 99), 0)
})

test('divides whole numbers', () => {
  assert.equal(divide(12, 4), 3)
  assert.equal(divide(7, 3), 2)
})

test('refuses to divide by zero', () => {
  assert.throws(() => divide(1, 0), RangeError)
})

test('finds the largest', () => {
  assert.equal(max(4, 9), 9)
  assert.equal(max(4, -9), 4)
})

test('finds the smallest', () => {
  assert.equal(min(4, 9), 4)
  assert.equal(min(4, -9), -9)
})

test('takes the absolute value', () => {
  assert.equal(abs(-5), 5)
  assert.equal(abs(5), 5)
})

test('raises to a power', () => {
  assert.equal(power(2, 3), 8)
  assert.equal(power(5, 0), 1)
})

test('recognises even numbers', () => {
  assert.equal(isEven(10), true)
  assert.equal(isEven(7), false)
})
