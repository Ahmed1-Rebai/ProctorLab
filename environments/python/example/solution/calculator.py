"""The reference solution of the example exam."""


def add(a: int, b: int) -> int:
    return a + b


def subtract(a: int, b: int) -> int:
    return a - b


def multiply(a: int, b: int) -> int:
    return a * b


def divide(a: int, b: int) -> int:
    return a // b


def maximum(a: int, b: int) -> int:
    return a if a >= b else b


def minimum(a: int, b: int) -> int:
    return a if a <= b else b


def abs_value(a: int) -> int:
    return -a if a < 0 else a


def power(base: int, exponent: int) -> int:
    result = 1
    for _ in range(exponent):
        result *= base
    return result


def is_even(a: int) -> bool:
    return a % 2 == 0
