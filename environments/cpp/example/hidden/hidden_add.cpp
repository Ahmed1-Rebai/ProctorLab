int add(int a, int b);
int subtract(int a, int b);
int multiply(int a, int b);
int divide(int a, int b);
int maximum(int a, int b);

int main() {
    if (add(3, 4) != 7 || add(2, -3) != -1) return 1;
    return 0;
}
