package lab12;

public class FibonacciTest {
    public static void main(String[] args) {
        for (int n = 0; n <= 10; n++) {
            System.out.println("fib(" + n + ") = " + Fibonacci.fib(n)
                    + ", fastFib(" + n + ") = " + Fibonacci.fastFib(n));
        }
    }
}
