import pytest

from calculator import abs_value, add, divide, is_even, maximum, minimum, multiply, power, subtract


def test_adds():
    assert add(3, 4) == 7
    assert add(2, -3) == -1


def test_subtracts():
    assert subtract(3, 2) == 1
    assert subtract(0, 5) == -5


def test_multiplies():
    assert multiply(3, 4) == 12
    assert multiply(0, 99) == 0


def test_divides_whole_numbers():
    assert divide(12, 4) == 3
    assert divide(7, 3) == 2


def test_refuses_to_divide_by_zero():
    with pytest.raises(ZeroDivisionError):
        divide(1, 0)


def test_finds_the_largest():
    assert maximum(4, 9) == 9
    assert maximum(4, -9) == 4


def test_finds_the_smallest():
    assert minimum(4, 9) == 4
    assert minimum(4, -9) == -9


def test_takes_the_absolute_value():
    assert abs_value(-5) == 5
    assert abs_value(5) == 5


def test_raises_to_a_power():
    assert power(2, 3) == 8
    assert power(5, 0) == 1


def test_recognises_even_numbers():
    assert is_even(10) is True
    assert is_even(7) is False
