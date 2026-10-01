int add(int a, int b);
int subtract(int a, int b);
int multiply(int a, int b);
int divide(int a, int b);
int maximum(int a, int b);

int main() {
    if (divide(12, 4) != 3 || divide(7, 3) != 2) return 1;
    return 0;
}
