package lab12;

public class FastFibonacciTimer extends CodeTimer {

    public double measureTimeOnOneSize(int inputSize, int runs) {
        Stopwatch watch = new Stopwatch();
        watch.start();

        for (int run = 0; run < runs; run++) {
            Fibonacci.fastFib(inputSize);
        }

        watch.stop();
        return watch.getElapsedTimeInSeconds();
    }
}
