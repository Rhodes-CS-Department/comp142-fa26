package lab12;

import java.util.List;

public class CodeTimerDemos {
    public static void main(String[] args) {
        measureSumOfArray();
        // measureSumOf2DArray();
        // measureFibonacci();
        // measureFastFibonacci();
        // measureBinarySearch();
    }

    public static void measureSumOfArray() {
        CodeTimer timer = new ArraySumTimer();
        timer.measureTimeOnAllSizes(List.of(1000, 2000, 4000, 8000, 16000, 32000, 64000), 100000);
    }

    public static void measureSumOf2DArray() {
        CodeTimer timer = new Array2DSumTimer();
        timer.measureTimeOnAllSizes(List.of(200, 400, 800, 1600, 3200), 1000);
    }

    public static void measureFibonacci() {
        CodeTimer timer = new FibonacciTimer();
        timer.measureTimeOnAllSizes(List.of(20, 21, 22, 23, 24, 25, 26, 27, 28), 1000);
    }

    public static void measureFastFibonacci() {
        CodeTimer timer = new FastFibonacciTimer();
        timer.measureTimeOnAllSizes(List.of(1000, 2000, 4000, 8000, 16000, 32000, 64000), 10000);
    }

    public static void measureBinarySearch() {
        CodeTimer timer = new BinarySearchTimer();
        timer.measureTimeOnAllSizes(List.of(1000, 2000, 4000, 8000, 16000, 32000, 64000, 128000,
                256000, 512000, 1024000), 10000000);
    }
}
