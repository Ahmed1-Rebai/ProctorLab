int add(int a, int b);
int subtract(int a, int b);
int multiply(int a, int b);
int divide(int a, int b);
int maximum(int a, int b);

int main() {
    if (multiply(3, 4) != 12 || multiply(0, 99) != 0) return 1;
    return 0;
}
