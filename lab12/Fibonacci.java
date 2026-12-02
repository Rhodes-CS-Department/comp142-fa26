package lab12;

public class Fibonacci {

    // The recursive version from lab 8.
    public static long fib(int n) {
        if (n <= 1) {
            return n;
        } else {
            long a = fib(n - 2);
            long b = fib(n - 1);
            return a + b;
        }
    }

    // A faster version, which saves each value in an array instead of recomputing it.
    public static long fastFib(int n) {
        long[] values = new long[n + 1];
        for (int i = 0; i <= n; i++) {
            if (i <= 1) {
                values[i] = i;
            } else {
                values[i] = values[i - 2] + values[i - 1];
            }
        }
        return values[n];
    }
}
