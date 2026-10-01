package exam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class HiddenCalculatorTest {

	private final Calculator calculator = new Calculator();

	@Test
	void adds() {
		assertEquals(7, calculator.add(3, 4));
		assertEquals(-1, calculator.add(2, -3));
	}

	@Test
	void subtracts() {
		assertEquals(1, calculator.subtract(3, 2));
		assertEquals(-5, calculator.subtract(0, 5));
	}

	@Test
	void multiplies() {
		assertEquals(12, calculator.multiply(3, 4));
		assertEquals(0, calculator.multiply(0, 99));
	}

	@Test
	void dividesWholeNumbers() {
		assertEquals(3, calculator.divide(12, 4));
		assertEquals(2, calculator.divide(7, 3));
	}

	@Test
	void refusesToDivideByZero() {
		assertThrows(ArithmeticException.class, () -> calculator.divide(1, 0));
	}

	@Test
	void findsTheLargest() {
		assertEquals(9, calculator.max(4, 9));
		assertEquals(4, calculator.max(4, -9));
	}

	@Test
	void findsTheSmallest() {
		assertEquals(4, calculator.min(4, 9));
		assertEquals(-9, calculator.min(4, -9));
	}

	@Test
	void takesTheAbsoluteValue() {
		assertEquals(5, calculator.abs(-5));
		assertEquals(5, calculator.abs(5));
	}

	@Test
	void raisesToAPower() {
		assertEquals(8, calculator.power(2, 3));
		assertEquals(1, calculator.power(5, 0));
	}

	@Test
	void recognisesEvenNumbers() {
		assertEquals(true, calculator.isEven(10));
		assertEquals(false, calculator.isEven(7));
	}

}
