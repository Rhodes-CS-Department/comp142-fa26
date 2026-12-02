package lab12;

public class Array2DSumTimer extends CodeTimer {

    public double measureTimeOnOneSize(int inputSize, int runs) {
        // Make a 2D array of random numbers from 0 to 10,000, with
        // "inputSize" rows and "inputSize" columns.
        int[][] randomNums = RandomArrayMaker.makeRandom2DArray(inputSize, 10000);

        Stopwatch watch = new Stopwatch();
        watch.start();

        for (int run = 0; run < runs; run++) {

            // Write code here to add up all the numbers in the "randomNums" array.

        }

        watch.stop();
        return watch.getElapsedTimeInSeconds();
    }
}
