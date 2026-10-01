package exam;

/** The reference solution of the example exam. */
public class Calculator {

	public int add(int a, int b) {
		return a + b;
	}

	public int subtract(int a, int b) {
		return a - b;
	}

	public int multiply(int a, int b) {
		return a * b;
	}

	public int divide(int a, int b) {
		if (b == 0) {
			throw new ArithmeticException("Division by zero");
		}
		return a / b;
	}

	public int max(int a, int b) {
		return a >= b ? a : b;
	}

	public int min(int a, int b) {
		return a <= b ? a : b;
	}

	public int abs(int a) {
		return a < 0 ? -a : a;
	}

	public int power(int base, int exponent) {
		int result = 1;
		for (int i = 0; i < exponent; i++) {
			result *= base;
		}
		return result;
	}

	public boolean isEven(int a) {
		return a % 2 == 0;
	}

}
