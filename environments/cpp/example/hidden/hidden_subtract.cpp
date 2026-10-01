int add(int a, int b);
int subtract(int a, int b);
int multiply(int a, int b);
int divide(int a, int b);
int maximum(int a, int b);

int main() {
    if (subtract(3, 2) != 1 || subtract(0, 5) != -5) return 1;
    return 0;
}
