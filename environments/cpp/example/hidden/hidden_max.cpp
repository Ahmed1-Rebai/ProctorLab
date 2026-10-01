int add(int a, int b);
int subtract(int a, int b);
int multiply(int a, int b);
int divide(int a, int b);
int maximum(int a, int b);

int main() {
    if (maximum(4, 9) != 9 || maximum(4, -9) != 4) return 1;
    return 0;
}
